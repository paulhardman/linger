package ie.ph.linger

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Changes the tempo of an audio file without changing its pitch, entirely on-device.
 *
 * The Android counterpart of the iOS `AudioProcessor`: the file is decoded, pushed through
 * Sonic (the same pitch-preserving time stretch ExoPlayer uses for playback speed) and
 * encoded as AAC in an `.m4a`, by Media3 Transformer.
 */
@OptIn(UnstableApi::class)
object AudioProcessor {
    val speedRange = 70..130

    class Failure(message: String) : Exception(message) {
        companion object {
            val unreadable = Failure("Linger can't read this audio file.")
            val renderFailed = Failure("Something went wrong while processing the audio.")
        }
    }

    /** Output name in the same style as the web app: `interview-75-slower.m4a`. */
    fun outputName(input: File, speed: Int): String {
        val direction = when {
            speed < 100 -> "slower"
            speed > 100 -> "faster"
            else -> "original"
        }
        return "${input.nameWithoutExtension}-$speed-$direction.m4a"
    }

    /**
     * Renders [input] at [speed] percent into a new `.m4a` in the cache directory.
     * [progress] is called on the main thread with values from 0 to 1.
     * Cancelling the coroutine stops the export and deletes the partial file.
     */
    suspend fun process(
        context: Context,
        input: File,
        speed: Int,
        progress: (Float) -> Unit,
    ): File {
        // The platform extractor reads fewer formats than Transformer (e.g. ADPCM WAV), so a
        // failed probe only means "assume stereo"; Transformer decides if the file is readable.
        val source = withContext(Dispatchers.IO) { probe(input) } ?: SourceInfo(channels = 2, sampleRate = 44_100)
        val folder = File(context.cacheDir, "Exports/${UUID.randomUUID()}").apply { mkdirs() }
        val output = File(folder, outputName(input, speed))

        try {
            // Transformer must be created and driven from a thread with a Looper.
            withContext(Dispatchers.Main) {
                render(context, input, speed / 100f, source, output, progress)
            }
        } catch (e: Throwable) {
            folder.deleteRecursively()
            throw e
        }
        return output
    }

    private class SourceInfo(val channels: Int, val sampleRate: Int)

    /** Reads what the encoder needs to know about the first audio track, if the platform can. */
    private fun probe(input: File): SourceInfo? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(input.path)
            (0 until extractor.trackCount)
                .map { extractor.getTrackFormat(it) }
                .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?.let {
                    SourceInfo(
                        channels = it.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
                        sampleRate = it.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                    )
                }
        } catch (e: Exception) {
            null
        } finally {
            extractor.release()
        }
    }

    /**
     * Surround to stereo. Media3 1.7 has no default coefficients above 2 channels, so these
     * are the usual ITU-R BS.775 ones (centre and surrounds at -3 dB, LFE dropped), scaled so
     * the loudest possible sum doesn't clip. Channel order is Android's: FL FR FC LFE BL BR SL SR.
     * Other layouts alternate channels left and right.
     */
    private fun stereoDownmix(inputChannels: Int): ChannelMixingMatrix {
        val k = 0.7071f
        // One (left, right) pair per input channel: row-major, input channels as rows.
        val rows: List<Pair<Float, Float>> = when (inputChannels) {
            6 -> listOf(1f to 0f, 0f to 1f, k to k, 0f to 0f, k to 0f, 0f to k)
            8 -> listOf(1f to 0f, 0f to 1f, k to k, 0f to 0f, k to 0f, 0f to k, k to 0f, 0f to k)
            else -> List(inputChannels) { if (it % 2 == 0) 1f to 0f else 0f to 1f }
        }
        val peak = maxOf(rows.sumOf { it.first.toDouble() }, rows.sumOf { it.second.toDouble() }).toFloat()
        val coefficients = rows.flatMap { listOf(it.first / peak, it.second / peak) }.toFloatArray()
        return ChannelMixingMatrix(inputChannels, 2, coefficients)
    }

    private suspend fun render(
        context: Context,
        input: File,
        rate: Float,
        source: SourceInfo,
        output: File,
        progress: (Float) -> Unit,
    ) = coroutineScope {
        // Tempo only: Sonic keeps the pitch at 1.0.
        val sonic = SonicAudioProcessor().apply {
            setSpeed(rate)
            setPitch(1f)
        }
        // At most stereo, like iOS: surround (e.g. 5.1 audio from a video) is downmixed first.
        val downmix = if (source.channels > 2) {
            ChannelMixingAudioProcessor().apply { putChannelMixingMatrix(stereoDownmix(source.channels)) }
        } else {
            null
        }
        val item = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(input)))
            .setRemoveVideo(true)  // e.g. album art in an MP3, or a video file
            .setEffects(Effects(listOfNotNull(downmix, sonic), emptyList()))
            .build()

        // Same bitrates as iOS: 96 kbps per channel (48 below 32 kHz).
        val channels = source.channels.coerceIn(1, 2)
        val bitratePerChannel = if (source.sampleRate >= 32_000) 96_000 else 48_000
        val encoderFactory = DefaultEncoderFactory.Builder(context)
            .setRequestedAudioEncoderSettings(
                AudioEncoderSettings.Builder().setBitrate(bitratePerChannel * channels).build()
            )
            .build()

        val done = CompletableDeferred<Unit>()
        val transformer = Transformer.Builder(context)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(encoderFactory)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    done.complete(Unit)
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException,
                ) {
                    val failure = when (exportException.errorCode) {
                        ExportException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                        ExportException.ERROR_CODE_DECODER_INIT_FAILED,
                        ExportException.ERROR_CODE_DECODING_FAILED -> Failure.unreadable
                        else -> Failure.renderFailed
                    }
                    done.completeExceptionally(failure)
                }
            })
            .build()

        transformer.start(item, output.path)
        val poller = launch {
            val holder = ProgressHolder()
            while (isActive) {
                if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                    progress(holder.progress / 100f)
                }
                delay(100)
            }
        }
        try {
            done.await()
            progress(1f)
        } finally {
            poller.cancel()
            if (!done.isCompleted) transformer.cancel()  // the speed or file changed
        }
    }
}
