/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.ui.sections

import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.agupta07505.smartisland.data.SmartIslandSettings
import com.agupta07505.smartisland.data.SmartIslandSettingsRepository
import com.agupta07505.smartisland.ui.glass.Card
import com.agupta07505.smartisland.util.FaceUnlockLog
import com.agupta07505.smartisland.util.FaceUnlockLogEvent
import com.agupta07505.smartisland.util.FaceUnlockMode
import com.agupta07505.smartisland.util.ShizukuManager
import com.agupta07505.smartisland.util.UnlockRecord
import com.agupta07505.smartisland.util.UnlockType
import com.agupta07505.smartisland.util.UnlockTypeTracker
import com.agupta07505.smartisland.util.quietly
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import androidx.compose.ui.res.stringResource
import com.agupta07505.smartisland.R

@Composable
fun FaceUnlockSection(
    settings: SmartIslandSettings,
    repository: SmartIslandSettingsRepository
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val capturingState = remember { mutableStateOf(false) }
    val busyState = remember { mutableStateOf(false) }
    val statusState = remember { mutableStateOf<String?>(null) }
    val captureTextState = remember { mutableStateOf<String?>(null) }
    val captureText by captureTextState
    val status by statusState
    val mode = FaceUnlockMode.fromId(settings.faceUnlockMode)
    val lastUnlock by UnlockTypeTracker.last.collectAsState()

    val saveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri: Uri? ->
        val text = captureText
        if (uri == null || text == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                quietly(false) {
                    context.contentResolver.openOutputStream(uri, "wt")
                        ?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
                }
            }
            context.showToast(if (ok) context.getString(R.string.fu_capture_saved) else context.getString(R.string.fu_saving_failed), long = true)
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FaceUnlockIntro(lastUnlock = lastUnlock)
            FaceUnlockModeChips(mode = mode, scope = scope, repository = repository)
            CaptureInstructions()
            CaptureControls(
                capturingState = capturingState,
                busyState = busyState,
                statusState = statusState,
                captureTextState = captureTextState,
                scope = scope,
                onSaveCapture = { saveLauncher.launch("smartisland_face_unlock_capture.txt") }
            )
            status?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
internal fun FaceStyleChips(selected: String, onSelect: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = selected == "square_tick",
            onClick = { onSelect("square_tick") },
            label = { Text(stringResource(R.string.fu_expanded)) }
        )
        FilterChip(
            selected = selected != "cutout" && selected != "square_tick",
            onClick = { onSelect("square") },
            label = { Text("Mix") }
        )
        FilterChip(
            selected = selected == "cutout",
            onClick = { onSelect("cutout") },
            label = { Text(stringResource(R.string.fu_cutout)) }
        )
    }
}

@Composable
private fun FaceUnlockIntro(lastUnlock: UnlockRecord?) {
    Text(
        text = stringResource(R.string.fu_title),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold
    )
    Text(
        text = stringResource(R.string.fu_desc),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Text(
        text = lastUnlock?.let {
            stringResource(R.string.fu_last_unlock, it.type.label, DateFormat.getTimeInstance().format(Date(it.atMillis)))
        } ?: stringResource(R.string.fu_last_none),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary
    )
}

@Composable
private fun FaceUnlockModeChips(
    mode: FaceUnlockMode,
    scope: CoroutineScope,
    repository: SmartIslandSettingsRepository
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = mode == FaceUnlockMode.FaceOnly,
            onClick = { scope.launch { repository.setFaceUnlockMode(FaceUnlockMode.FaceOnly.id) } },
            label = { Text(stringResource(R.string.fu_face_only)) }
        )
        FilterChip(
            selected = mode == FaceUnlockMode.Any,
            onClick = { scope.launch { repository.setFaceUnlockMode(FaceUnlockMode.Any.id) } },
            label = { Text(stringResource(R.string.fu_any)) }
        )
    }
}

@Composable
private fun CaptureInstructions() {
    Text(
        text = "Capture face unlock log",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold
    )
    Text(
        text = stringResource(R.string.fu_capture_steps),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun CaptureControls(
    capturingState: MutableState<Boolean>,
    busyState: MutableState<Boolean>,
    statusState: MutableState<String?>,
    captureTextState: MutableState<String?>,
    scope: CoroutineScope,
    onSaveCapture: () -> Unit
) {
    val capturing by capturingState
    val captureText by captureTextState
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!capturing) {
            StartCaptureButton(
                busyState = busyState,
                capturingState = capturingState,
                statusState = statusState,
                captureTextState = captureTextState,
                scope = scope
            )
        } else {
            StopCaptureButton(
                busyState = busyState,
                capturingState = capturingState,
                statusState = statusState,
                captureTextState = captureTextState,
                scope = scope
            )
        }
        OutlinedButton(
            enabled = captureText != null && !capturing,
            onClick = onSaveCapture
        ) { Text(stringResource(R.string.fu_save_capture)) }
    }
}

@Composable
private fun StartCaptureButton(
    busyState: MutableState<Boolean>,
    capturingState: MutableState<Boolean>,
    statusState: MutableState<String?>,
    captureTextState: MutableState<String?>,
    scope: CoroutineScope
) {
    var busy by busyState
    var capturing by capturingState
    var status by statusState
    var captureText by captureTextState
    val context = LocalContext.current
    Button(
        enabled = !busy,
        onClick = {
            if (!ShizukuManager.hasPermission()) {
                status = context.getString(R.string.fu_shizuku_not_allowed)
                return@Button
            }
            busy = true
            scope.launch {
                val result = ShizukuManager.runShellForOutput(
                    "log -t ${FaceUnlockLog.CAPTURE_TAG} ${FaceUnlockLog.CAPTURE_MARKER_TEXT}"
                )
                busy = false
                if (result.isSuccess) {
                    capturing = true
                    captureText = null
                    status = "Recording. Unlock with your face now, then come back."
                } else {
                    status = "Could not start: ${result.exceptionOrNull()?.localizedMessage ?: "shell error"}"
                }
            }
        }
    ) { Text("Start") }
}

@Composable
private fun StopCaptureButton(
    busyState: MutableState<Boolean>,
    capturingState: MutableState<Boolean>,
    statusState: MutableState<String?>,
    captureTextState: MutableState<String?>,
    scope: CoroutineScope
) {
    var busy by busyState
    var capturing by capturingState
    var status by statusState
    var captureText by captureTextState
    Button(
        enabled = !busy,
        onClick = {
            busy = true
            scope.launch {
                val result = ShizukuManager.runShellForOutput("logcat -d -v threadtime -b main,system,events -t 30000")
                busy = false
                capturing = false
                val dump = result.getOrNull()
                if (dump == null) {
                    status = "Could not read the log: ${result.exceptionOrNull()?.localizedMessage ?: "shell error"}"
                    return@launch
                }
                val lines = FaceUnlockLog.extractCapture(dump)
                val found = FaceUnlockLog.summarize(lines)
                val unlocks = FaceUnlockLog.summarizeUnlocks(lines)
                val unlockSummary = UnlockType.entries.joinToString(" ") {
                    "${it.name.lowercase()}=${unlocks[it] ?: 0}"
                }
                captureText = buildString {
                    appendLine("Smart Island face unlock capture")
                    appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
                    appendLine("Build: ${Build.DISPLAY}")
                    appendLine(
                        "Detected: start=${found[FaceUnlockLogEvent.Start] ?: 0} " +
                            "success=${found[FaceUnlockLogEvent.Success] ?: 0} " +
                            "failure=${found[FaceUnlockLogEvent.Failure] ?: 0} " +
                            "ended=${found[FaceUnlockLogEvent.End] ?: 0}"
                    )
                    appendLine("Unlock types: $unlockSummary")
                    appendLine("Lines: ${lines.size} (lines the detector recognised end with <<< what it found)")
                    appendLine()
                    lines.forEach { line ->
                        val note = FaceUnlockLog.annotation(line)
                        appendLine(if (note == null) line else "$line   <<< $note")
                    }
                }
                val rawLineCount = dump.lineSequence().count { it.isNotBlank() }
                val markerFound = dump.contains(FaceUnlockLog.CAPTURE_MARKER_TEXT)
                val emptyHint = when {
                    lines.isNotEmpty() -> ""
                    rawLineCount == 0 -> " Logcat returned no output (system logging may be disabled on this ROM)."
                    else -> " Read $rawLineCount raw lines (marker=${if (markerFound) "found" else "missing"}), none matched face/unlock filters."
                }
                status = "Captured ${lines.size} lines. Face: " +
                    "start ${found[FaceUnlockLogEvent.Start] ?: 0}, success ${found[FaceUnlockLogEvent.Success] ?: 0}, " +
                    "failure ${found[FaceUnlockLogEvent.Failure] ?: 0}, ended ${found[FaceUnlockLogEvent.End] ?: 0}. " +
                    "Unlocks: $unlockSummary.$emptyHint"
            }
        }
    ) { Text("Stop") }
}
