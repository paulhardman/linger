package ie.ph.linger

import android.content.ClipData
import android.content.ComponentName
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import ie.ph.linger.LingerViewModel.ExportState
import java.io.File
import kotlin.math.roundToInt

// Theme (matches the web app's CSS variables and the iOS app)

object Theme {
    val background = Color(0xFFFFFFFF)
    val border = Color(0xFFE6EBF7)
    val accent = Color(0xFF3B6CFF)
    val tint = Color(0xFFF3F6FF)
    val text = Color(0xFF1B2340)
    val muted = Color(0xFF8A93AD)
    val error = Color(0xFFF03E5E)
    val gradient = Brush.linearGradient(  // top-left to bottom-right
        listOf(Color(0xFF36C6FF), Color(0xFF3B6CFF), Color(0xFF6A4DFF))
    )
}

private object Type {
    val largeTitle = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Theme.text)
    val headline = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Theme.text)
    val subheadline = TextStyle(fontSize = 15.sp, color = Theme.muted, textAlign = TextAlign.Center)
    val footnote = TextStyle(fontSize = 13.sp, color = Theme.muted)
    val caption = TextStyle(fontSize = 12.sp, color = Theme.muted, fontFeatureSettings = "tnum")
}

private fun Modifier.card() = this
    .clip(RoundedCornerShape(18.dp))
    .background(Theme.background)
    .border(BorderStroke(1.dp, Theme.border), RoundedCornerShape(18.dp))

@Composable
fun LingerScreen(model: LingerViewModel) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(model::open)
    }
    MaterialTheme(colorScheme = lightColorScheme(
            primary = Theme.accent,
            background = Theme.background,
            surface = Theme.background,
            surfaceContainerHigh = Theme.background,  // dialogs
            onSurface = Theme.text,
            onSurfaceVariant = Theme.muted,
        )) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Theme.background)
                .safeDrawingPadding()  // scroll between the status and navigation bars
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                Header()
                FileSection(model) { picker.launch(arrayOf("audio/*")) }
                if (model.file != null) PlayerSection(model)
                SpeedSection(model)
                if (model.file != null) ExportSection(model)
            }
        }

        model.importError?.let { message ->
            AlertDialog(
                onDismissRequest = { model.importError = null },
                confirmButton = { TextButton(onClick = { model.importError = null }) { Text("OK") } },
                title = { Text("Couldn't open file") },
                text = { Text(message) },
            )
        }
    }
}

// Sections

@Composable
private fun Header() {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LogoMark(Modifier.size(64.dp))
        Text("Linger", style = Type.largeTitle)
        Text("Slow down or speed up audio without changing the pitch.", style = Type.subheadline)
    }
}

@Composable
private fun FileSection(model: LingerViewModel, choose: () -> Unit) {
    val hasFile = model.file != null
    Row(
        Modifier
            .fillMaxWidth()
            .card()
            .clickable(onClick = choose)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier
                .size(44.dp)
                .background(Theme.tint, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (hasFile) Icons.Rounded.GraphicEq else Icons.Rounded.Add,
                contentDescription = null,
                tint = Theme.accent,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                model.fileName ?: "Choose an audio file",
                style = Type.headline,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (hasFile) "Tap to choose a different file" else "MP3, M4A, WAV and more",
                style = Type.footnote,
            )
        }
    }
}

@Composable
private fun PlayerSection(model: LingerViewModel) {
    Row(
        Modifier
            .fillMaxWidth()
            .card()
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            Modifier
                .size(56.dp)
                .shadow(10.dp, CircleShape, ambientColor = Theme.accent, spotColor = Theme.accent)
                .background(Theme.gradient, CircleShape)
                .clickable(onClick = model::togglePlayback)
                .semantics { contentDescription = if (model.isPlaying) "Pause" else "Play" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (model.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(30.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            LingerSlider(
                value = model.currentTime.toFloat(),
                onValueChange = { model.seek(it.toDouble()) },
                valueRange = 0f..maxOf(model.duration, 0.1).toFloat(),
                modifier = Modifier.semantics { contentDescription = "Playback position" },
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTime(model.currentTime), style = Type.caption)
                Text(formatTime(model.duration), style = Type.caption)
            }
        }
    }
}

@Composable
private fun SpeedSection(model: LingerViewModel) {
    val range = AudioProcessor.speedRange
    Column(
        Modifier
            .fillMaxWidth()
            .card()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("Speed", style = Type.headline, modifier = Modifier.alignByBaseline())
            Spacer(Modifier.weight(1f))
            AnimatedContent(
                targetState = model.speed,
                transitionSpec = {
                    val up = targetState > initialState
                    (slideInVertically { if (up) it / 2 else -it / 2 } + fadeIn()) togetherWith
                        (slideOutVertically { if (up) -it / 2 else it / 2 } + fadeOut())
                },
                modifier = Modifier.alignByBaseline(),
                label = "speed",
            ) { speed ->
                Text(
                    "$speed%",
                    style = TextStyle(
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        brush = Theme.gradient,
                        fontFeatureSettings = "tnum",
                    ),
                )
            }
        }
        LingerSlider(
            value = model.speed.toFloat(),
            onValueChange = { model.updateSpeed(it.roundToInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            modifier = Modifier.semantics {
                contentDescription = "Speed"
                stateDescription = "${model.speed} percent"
            },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            for (preset in listOf(70, 100, 130)) {
                val selected = model.speed == preset
                Text(
                    "$preset%",
                    style = TextStyle(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) Color.White else Theme.accent,
                        textAlign = TextAlign.Center,
                    ),
                    modifier = Modifier
                        .width(64.dp)  // equal widths keep the middle chip centred
                        .clip(CircleShape)
                        .background(if (selected) Theme.gradient else SolidColor(Theme.tint))
                        .clickable { model.updateSpeed(preset) }
                        .padding(vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun ExportSection(model: LingerViewModel) {
    val context = LocalContext.current
    when (val state = model.exportState) {
        is ExportState.Idle, is ExportState.Failed -> Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PrimaryButton("Process & Share", Icons.Rounded.Share, model::export)
            if (state is ExportState.Failed) {
                Text(state.message, style = Type.footnote.copy(color = Theme.error))
            }
        }

        is ExportState.Processing -> Column(
            Modifier
                .fillMaxWidth()
                .card()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LinearProgressIndicator(
                progress = { state.fraction },
                modifier = Modifier.fillMaxWidth(),
                color = Theme.accent,
                trackColor = Theme.border,
                strokeCap = StrokeCap.Round,
                drawStopIndicator = {},
            )
            Text(
                "Processing… ${(state.fraction * 100).toInt()}%",
                style = Type.footnote.copy(fontFeatureSettings = "tnum"),
            )
        }

        is ExportState.Finished -> {
            val save = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("audio/mp4")
            ) { uri ->
                uri ?: return@rememberLauncherForActivityResult
                model.saveCopy(uri) { ok ->
                    val message = if (ok) "Saved" else "Couldn't save the file"
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                }
            }
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PrimaryButton("Share", Icons.Rounded.Share) { share(context, state.file) }
                Text(
                    state.file.name,
                    style = Type.footnote.copy(color = Theme.text, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
                Text("Send it to another app, or save a copy to your phone.", style = Type.footnote)
                TextButton(onClick = { save.launch(state.file.name) }) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save to device", style = Type.headline.copy(color = Theme.accent, fontSize = 15.sp))
                }
            }
        }
    }
}

// Pieces

@Composable
private fun PrimaryButton(label: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .shadow(12.dp, RoundedCornerShape(16.dp), ambientColor = Theme.accent, spotColor = Theme.accent)
            .background(Theme.gradient, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = Type.headline.copy(color = Color.White))
    }
}

/** A thin track and a white thumb, like the iOS slider. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LingerSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
) {
    Slider(
        value = value,
        onValueChange = onValueChange,
        valueRange = valueRange,
        modifier = modifier,
        thumb = {
            Box(
                Modifier
                    .size(26.dp)
                    .shadow(3.dp, CircleShape)
                    .background(Color.White, CircleShape)
            )
        },
        track = { state ->
            val span = state.valueRange.endInclusive - state.valueRange.start
            val fraction = if (span > 0) ((state.value - state.valueRange.start) / span).coerceIn(0f, 1f) else 0f
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Theme.border)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(fraction)
                        .fillMaxHeight()
                        .background(Theme.accent)
                )
            }
        },
    )
}

/** The waveform logo, using the same bar geometry as `tools/make_icons.py`. */
@Composable
fun LogoMark(modifier: Modifier = Modifier) {
    Canvas(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Theme.gradient)
            .clearAndSetSemantics {},
    ) {
        val k = size.width / 512
        for ((x0, x1, y0, y1) in LOGO_BARS) {
            val width = (x1 - x0 + 1) * k
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(x0 * k, y0 * k),
                size = Size(width, (y1 - y0 + 1) * k),
                cornerRadius = CornerRadius(width / 2),
            )
        }
    }
}

private val LOGO_BARS = listOf(
    listOf(113f, 129f, 213f, 298f), listOf(146f, 162f, 177f, 334f), listOf(180f, 196f, 134f, 377f),
    listOf(214f, 230f, 170f, 341f), listOf(248f, 264f, 113f, 398f), listOf(281f, 297f, 156f, 355f),
    listOf(315f, 331f, 192f, 320f), listOf(349f, 365f, 149f, 363f), listOf(383f, 398f, 206f, 305f),
)

private fun share(context: android.content.Context, file: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "audio/mp4"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri(file.name, uri)  // lets the chooser preview the file name
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(send, null).apply {
        // Sharing back into Linger itself would just reload the file.
        putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(context, MainActivity::class.java)))
    }
    context.startActivity(chooser)
}

private fun formatTime(seconds: Double): String {
    if (!seconds.isFinite() || seconds <= 0) return "0:00"
    val total = seconds.toInt()
    return "%d:%02d".format(total / 60, total % 60)
}
