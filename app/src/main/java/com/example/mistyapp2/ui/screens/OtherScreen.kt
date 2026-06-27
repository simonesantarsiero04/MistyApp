package com.example.mistyapp2.ui.screens

import com.example.mistyapp2.ui.viewmodel.MistyViewModel

// Pattern: Observer — raccoglie MistyControlState per comandi di sistema e dati live

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
fun OtherScreen(viewModel: MistyViewModel) {
    val controlState by viewModel.controlState.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LessonsSection()
        TakePictureSection(
            onTakePictureSequence = { onResult -> viewModel.takePictureSequence(onResult) },
            onSave                = { bytes, fileName, onResult -> viewModel.savePhotoToGallery(fileName, bytes, onResult) }
        )
        SystemSection(
            onReboot = { viewModel.reboot() },
            onHalt   = { viewModel.halt() }
        )
        LiveDataSection(
            isConnected  = controlState.isConnectedToSensors,
            bumpSensors  = controlState.bumpSensors,
            touchSensors = controlState.touchSensors,
            onConnect    = { viewModel.connectSensors() },
            onDisconnect = { viewModel.disconnectSensors() }
        )
    }
}

// ---------------------------------------------------------------------------
// Lessons — link esterno al sito Misty
// ---------------------------------------------------------------------------

@Composable
private fun LessonsSection() {
    val context = LocalContext.current
    SectionCard(title = "Resources") {
        Button(
            onClick  = {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://lessons.mistyrobotics.com/"))
                )
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector        = Icons.Default.Language,
                contentDescription = null,
                modifier           = Modifier.size(18.dp)
            )
            Text("  Misty Lessons")
        }
    }
}

// ---------------------------------------------------------------------------
// Take Picture — scatta foto RGB, Misty la mostra sul display, l'app la mostra inline
// ---------------------------------------------------------------------------

@Composable
private fun TakePictureSection(
    onTakePictureSequence: ((ByteArray?, String?) -> Unit) -> Unit,
    onSave               : (bytes: ByteArray, fileName: String, onResult: (Boolean, String) -> Unit) -> Unit
) {
    var photoBytes by remember { mutableStateOf<ByteArray?>(null) }
    var isLoading  by remember { mutableStateOf(false) }
    var errorMsg   by remember { mutableStateOf<String?>(null) }
    var isSaving   by remember { mutableStateOf(false) }
    var saveMsg    by remember { mutableStateOf<String?>(null) }

    SectionCard(title = "Take Picture") {
        Button(
            onClick = {
                isLoading = true
                photoBytes = null
                errorMsg = null
                saveMsg = null
                onTakePictureSequence { bytes, error ->
                    isLoading = false
                    photoBytes = bytes
                    errorMsg = error
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled  = !isLoading
        ) {
            Icon(
                imageVector        = Icons.Default.CameraAlt,
                contentDescription = null,
                modifier           = Modifier.size(18.dp)
            )
            Text(if (isLoading) "  Taking photo" else "  Take Picture")
        }

        if (isLoading) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                CircularProgressIndicator()
            }
        }

        errorMsg?.let { err ->
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text  = err,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        photoBytes?.let { bytes ->
            val bitmap = remember(bytes) {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
            bitmap?.let { bmp ->
                Spacer(modifier = Modifier.height(8.dp))
                Image(
                    bitmap             = bmp.asImageBitmap(),
                    contentDescription = "Photo captured by Misty",
                    contentScale       = ContentScale.Fit,
                    modifier           = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        isSaving = true
                        saveMsg = null
                        onSave(bytes, "misty_capture") { _, msg ->
                            isSaving = false
                            saveMsg = msg
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled  = !isSaving
                ) {
                    Icon(
                        imageVector        = Icons.Default.FileDownload,
                        contentDescription = null,
                        modifier           = Modifier.size(16.dp)
                    )
                    Text(if (isSaving) "  Saving" else "  Download to Gallery")
                }
                saveMsg?.let { msg ->
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text  = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (msg.startsWith("Saved")) Color(0xFF2E7D32)
                                else MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Sistema (Reboot / Halt)
// ---------------------------------------------------------------------------

@Composable
private fun SystemSection(onReboot: () -> Unit, onHalt: () -> Unit) {
    var showRebootDialog by remember { mutableStateOf(false) }
    var showHaltDialog   by remember { mutableStateOf(false) }

    SectionCard(title = "System") {
        Row(
            modifier              = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick  = { showRebootDialog = true },
                colors   = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor   = MaterialTheme.colorScheme.onSecondaryContainer
                ),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Text("  Restart")
            }

            Button(
                onClick  = { showHaltDialog = true },
                colors   = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor   = MaterialTheme.colorScheme.onErrorContainer
                ),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Warning, contentDescription = null, modifier = Modifier.size(16.dp))
                Text("  Halt")
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text  = "Halt immediately stops all motors and processes. Use only in an emergency.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        )
    }

    if (showRebootDialog) {
        AlertDialog(
            onDismissRequest = { showRebootDialog = false },
            icon             = { Icon(Icons.Default.PowerSettingsNew, contentDescription = null) },
            title            = { Text("Restart Misty?") },
            text             = { Text("Misty will reboot. This takes about 30 seconds.") },
            confirmButton    = {
                Button(onClick = { onReboot(); showRebootDialog = false }) { Text("Restart") }
            },
            dismissButton    = {
                TextButton(onClick = { showRebootDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showHaltDialog) {
        AlertDialog(
            onDismissRequest = { showHaltDialog = false },
            icon             = {
                Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            },
            title            = { Text("Halt Misty?") },
            text             = {
                Text("This will immediately stop all motors and systems. Misty will need to be restarted manually.")
            },
            confirmButton    = {
                Button(
                    onClick = { onHalt(); showHaltDialog = false },
                    colors  = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Halt") }
            },
            dismissButton    = {
                TextButton(onClick = { showHaltDialog = false }) { Text("Cancel") }
            }
        )
    }
}

// ---------------------------------------------------------------------------
// Live Data — bump e touch sensor come griglia di indicatori colorati
// ---------------------------------------------------------------------------

// Chiavi = sensorId dalla API Misty
private val bumpPositions = listOf(
    "bfl" to "Left Front",
    "bfr" to "Right Front",
    "brl" to "Left Back",
    "brr" to "Right Back"
)

// Chiavi = sensorPosition dalla API Misty
private val touchPositions = listOf(
    "HeadFront" to "Head Front",
    "Chin"      to "Chin",
    "HeadLeft"  to "Head Left",
    "HeadRight" to "Head Right",
    "HeadBack"  to "Head Rear",
    "Scruff"    to "Scruff"
)

@Composable
private fun LiveDataSection(
    isConnected  : Boolean,
    bumpSensors  : Map<String, Boolean>,
    touchSensors : Map<String, Boolean>,
    onConnect    : () -> Unit,
    onDisconnect : () -> Unit
) {
    SectionCard(title = "Live Data") {
        Row(
            modifier              = Modifier.fillMaxWidth(),
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text       = if (isConnected) "Connected" else "Not connected",
                    style      = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color      = if (isConnected) Color(0xFF2E7D32)
                                 else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text  = "Bump & Touch sensors",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(
                onClick = if (isConnected) onDisconnect else onConnect,
                colors  = if (isConnected)
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor   = MaterialTheme.colorScheme.onErrorContainer
                    )
                else ButtonDefaults.buttonColors()
            ) {
                Text(if (isConnected) "Disconnect" else "Connect")
            }
        }

        if (isConnected) {
            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text  = "Bump Sensors",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            SensorGrid(sensors = bumpSensors, positions = bumpPositions)

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text  = "Cap Touch Sensors",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            SensorGrid(sensors = touchSensors, positions = touchPositions)
        }
    }
}

@Composable
private fun SensorGrid(
    sensors  : Map<String, Boolean>,
    positions: List<Pair<String, String>>
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        positions.chunked(2).forEach { row ->
            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { (key, label) ->
                    SensorButton(
                        label    = label,
                        isActive = sensors[key] == true,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SensorButton(label: String, isActive: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (isActive) Color(0xFF4CAF50)
                else MaterialTheme.colorScheme.surfaceVariant
            )
            .padding(vertical = 10.dp, horizontal = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text      = label,
            style     = MaterialTheme.typography.bodySmall,
            color     = if (isActive) Color.White
                        else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

