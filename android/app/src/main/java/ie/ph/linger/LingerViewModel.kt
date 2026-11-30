package ie.ph.linger

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * App state: the chosen file, live preview playback, and the export.
 *
 * Preview playback runs in [PlaybackService] at the chosen speed with the pitch kept, so
 * moving the speed slider changes what you hear immediately, with no processing.
 * Only "Process & Share" renders a new file (see [AudioProcessor]).
 */
class LingerViewModel(app: Application) : AndroidViewModel(app) {
    sealed interface ExportState {
        data object Idle : ExportState
        data class Processing(val fraction: Float) : ExportState
        data class Finished(val file: File) : ExportState
        data class Failed(val message: String) : ExportState
    }

    var file by mutableStateOf<File?>(null)
        private set
    var duration by mutableDoubleStateOf(0.0)
        private set
    var currentTime by mutableDoubleStateOf(0.0)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var exportState by mutableStateOf<ExportState>(ExportState.Idle)
        private set
    var importError by mutableStateOf<String?>(null)
    var speed by mutableIntStateOf(90)
        private set

    val fileName: String? get() = file?.nameWithoutExtension

    private val prefs = app.getSharedPreferences("linger", Context.MODE_PRIVATE)
    private val controllerFuture = MediaController.Builder(
        app, SessionToken(app, ComponentName(app, PlaybackService::class.java))
    ).buildAsync()
    private var controller: MediaController? = null
    private var exportJob: Job? = null

    private val rate get() = speed / 100f
    private val exportsFolder get() = File(getApplication<Application>().cacheDir, "Exports")
    private val importFolder get() = File(getApplication<Application>().cacheDir, "Imported")

    init {
        val saved = prefs.getInt(SPEED_KEY, 0)
        speed = if (saved in AudioProcessor.speedRange) saved else 90
        exportsFolder.deleteRecursively()  // leftovers from a previous launch

        viewModelScope.launch {
            val c = controllerFuture.await()
            controller = c
            c.setPlaybackParameters(PlaybackParameters(rate))
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = sync(player)
            })
            // Reopened while the service was still playing: pick up where it is.
            if (file == null) {
                c.currentMediaItem?.localConfiguration?.uri?.path
                    ?.let(::File)?.takeIf { it.exists() }
                    ?.let { file = it }
            }
            sync(c)
        }
        // The player only reports its position when asked.
        viewModelScope.launch {
            while (true) {
                controller?.takeIf { it.isPlaying }?.let { currentTime = it.currentPosition / 1000.0 }
                delay(200)
            }
        }
    }

    private fun sync(player: Player) {
        if (player.playbackState == Player.STATE_ENDED) {
            player.pause()
            player.seekTo(0)
            currentTime = 0.0
        }
        isPlaying = player.playWhenReady && player.playbackState != Player.STATE_ENDED
        if (player.duration != C.TIME_UNSET && player.mediaItemCount > 0) {
            duration = player.duration / 1000.0
        }
    }

    fun updateSpeed(value: Int) {
        if (value == speed) return
        speed = value
        prefs.edit { putInt(SPEED_KEY, value) }
        controller?.setPlaybackParameters(PlaybackParameters(rate))
        cancelExport()
    }

    // Importing

    /** Copies a picked or shared file into the app's own storage and loads it. */
    fun open(uri: Uri) {
        val context = getApplication<Application>()
        viewModelScope.launch {
            val name = displayName(context, uri)
            // A fresh folder per import, so a failed copy leaves the current file playable.
            val copy = withContext(Dispatchers.IO) {
                val folder = File(importFolder, UUID.randomUUID().toString())
                try {
                    folder.mkdirs()
                    val target = File(folder, name ?: "audio")
                    context.contentResolver.openInputStream(uri)!!.use { input ->
                        target.outputStream().use { input.copyTo(it) }
                    }
                    target
                } catch (e: Exception) {
                    folder.deleteRecursively()
                    null
                }
            }
            if (copy == null) {
                importError = if (name != null) "Linger couldn't open “$name”." else "Linger couldn't open this file."
                return@launch
            }
            pause()
            load(copy)
            // Keep only the current file.
            importFolder.listFiles()?.filter { it != copy.parentFile }?.forEach { it.deleteRecursively() }
        }
    }

    private suspend fun load(copy: File) {
        cancelExport()
        file = copy
        currentTime = 0.0
        duration = 0.0
        val item = MediaItem.Builder()
            .setUri(Uri.fromFile(copy))
            .setMediaMetadata(
                MediaMetadata.Builder().setTitle(copy.nameWithoutExtension).setArtist("Linger").build()
            )
            .build()
        val c = controllerFuture.await()
        c.setMediaItem(item)
        c.prepare()
    }

    private fun displayName(context: Context, uri: Uri): String? {
        val queried = try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (e: Exception) {
            null
        }
        val fromPath = uri.takeIf { it.scheme == "file" }?.lastPathSegment
        return (queried ?: fromPath)?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
    }

    // Playback

    fun togglePlayback() = if (isPlaying) pause() else play()

    fun play() {
        val c = controller ?: return
        if (file == null) return
        c.setPlaybackParameters(PlaybackParameters(rate))
        c.play()
        isPlaying = true
    }

    fun pause() {
        controller?.pause()
        isPlaying = false
    }

    fun seek(seconds: Double) {
        currentTime = seconds
        controller?.seekTo((seconds * 1000).toLong())
    }

    // Exporting

    fun export() {
        val input = file ?: return
        cancelExport()
        exportState = ExportState.Processing(0f)
        val speed = speed
        exportJob = viewModelScope.launch {
            try {
                val output = AudioProcessor.process(getApplication(), input, speed) { fraction ->
                    if (exportState is ExportState.Processing) {
                        exportState = ExportState.Processing(fraction)
                    }
                }
                exportState = ExportState.Finished(output)
            } catch (e: CancellationException) {
                throw e  // speed or file changed mid-export; state was already reset
            } catch (e: Exception) {
                exportState = ExportState.Failed(e.message ?: AudioProcessor.Failure.renderFailed.message!!)
            }
        }
    }

    /** Copies the processed file to a place the user picked (the "Save" button). */
    fun saveCopy(destination: Uri, onDone: (Boolean) -> Unit) {
        val finished = exportState as? ExportState.Finished ?: return
        val context = getApplication<Application>()
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(destination)!!.use { out ->
                        finished.file.inputStream().use { it.copyTo(out) }
                    }
                    true
                } catch (e: Exception) {
                    false
                }
            }
            onDone(ok)
        }
    }

    private fun cancelExport() {
        exportJob?.cancel()
        exportJob = null
        (exportState as? ExportState.Finished)?.file?.parentFile?.deleteRecursively()
        exportState = ExportState.Idle
    }

    override fun onCleared() {
        // Playback carries on in the service if it's playing; it stops when paused and swiped away.
        MediaController.releaseFuture(controllerFuture)
    }

    /**
     * Sets up Play Store screenshot states (debug builds only), from intent extras:
     *
     *     adb shell am start -n ie.ph.linger/.MainActivity --ei speed 80 \
     *         --es LingerDemoFile /data/local/tmp/file.m4a --ei LingerDemoSeek 252 --ez LingerDemoExport true
     *
     * See `android/tools/make_screenshots.sh`.
     */
    fun runScreenshotDemo(path: String, speed: Int, seekSeconds: Int, export: Boolean) {
        viewModelScope.launch {
            if (speed in AudioProcessor.speedRange) updateSpeed(speed)
            val source = File(path)
            importFolder.deleteRecursively()
            val copy = File(importFolder, "demo/${source.name}").apply { parentFile!!.mkdirs() }
            withContext(Dispatchers.IO) { source.copyTo(copy, overwrite = true) }
            load(copy)
            while (duration == 0.0) delay(50)  // wait for the duration so the seek lands
            if (seekSeconds > 0) seek(seekSeconds.toDouble())
            if (export) export()
        }
    }

    private companion object {
        const val SPEED_KEY = "speed"
    }
}
