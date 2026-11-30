package ie.ph.linger

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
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
        val source = withContext(Dispatchers.IO) { probe(input) } ?: throw Failure.unreadable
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

    /** Checks there's a decodable audio track, and reads what the encoder needs to know. */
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
        val item = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(input)))
            .setRemoveVideo(true)  // e.g. album art in an MP3, or a video file
            .setEffects(Effects(listOf(sonic), emptyList()))
            .build()

        // Same bitrates as iOS: 96 kbps per channel (48 below 32 kHz), at most stereo.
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
