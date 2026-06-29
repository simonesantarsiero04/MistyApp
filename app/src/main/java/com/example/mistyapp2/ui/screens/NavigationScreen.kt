package com.example.mistyapp2.ui.screens

import com.example.mistyapp2.ui.viewmodel.MistyViewModel

// Pattern: Observer — reagisce agli aggiornamenti di MistyViewModel per il controllo di movimento

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

// Schermata Drive: video feed + joystick + stop + speed + flashlight
@Composable
fun DriveScreen(viewModel: MistyViewModel) {
    val driveState      by viewModel.driveState.collectAsState()
    val commandError    by viewModel.commandError.collectAsState()
    val streamFrame     by viewModel.streamFrame.collectAsState()
    var speedMultiplier by remember { mutableFloatStateOf(0.7f) }
    var showSpeedOptions by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        // Area video
        CameraView(
            isStreaming  = driveState.isCameraStreaming,
            frame        = streamFrame,
            streamError  = commandError?.takeIf { it.startsWith("Stream error") },
            modifier     = Modifier
                .fillMaxWidth()
                .weight(1f)
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Barra controlli: Camera | Flashlight | Speed
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors   = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(
                    modifier              = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment     = Alignment.CenterVertically
                ) {
                    // Toggle camera stream
                    FilledTonalButton(
                        onClick  = {
                            if (driveState.isCameraStreaming) viewModel.stopCameraStream()
                            else viewModel.startCameraStream()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector        = if (driveState.isCameraStreaming) Icons.Default.Videocam else Icons.Default.VideocamOff,
                            contentDescription = null,
                            modifier           = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (driveState.isCameraStreaming) "Camera On" else "Camera Off",
                            style = MaterialTheme.typography.labelMedium)
                    }

                    // Toggle flashlight
                    FilledTonalButton(
                        onClick  = { viewModel.setFlashlight(!driveState.isFlashlightOn) },
                        modifier = Modifier.weight(1f),
                        colors   = if (driveState.isFlashlightOn)
                            ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        else ButtonDefaults.filledTonalButtonColors()
                    ) {
                        Icon(
                            imageVector        = if (driveState.isFlashlightOn) Icons.Default.FlashOn else Icons.Default.FlashOff,
                            contentDescription = null,
                            modifier           = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (driveState.isFlashlightOn) "Light On" else "Light Off",
                            style = MaterialTheme.typography.labelMedium)
                    }

                    // Speed indicator/toggle
                    FilledTonalButton(
                        onClick  = { showSpeedOptions = !showSpeedOptions },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Speed ${(speedMultiplier * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium)
                    }
                }

                // Speed slider (visibile solo quando aperto)
                if (showSpeedOptions) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier          = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text  = "Speed",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.width(44.dp)
                        )
                        Slider(
                            value         = speedMultiplier,
                            onValueChange = { speedMultiplier = it },
                            valueRange    = 0.1f..1.0f,
                            steps         = 8,
                            modifier      = Modifier.weight(1f)
                        )
                        Text(
                            text  = "${(speedMultiplier * 100).roundToInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.width(36.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Tasto sinistra + Joystick + Stop/Destra
        Row(
            modifier              = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment     = Alignment.Bottom
        ) {
            TurnButton(
                icon    = Icons.Default.RotateLeft,
                label   = "Left",
                onDrive = { viewModel.drive(0f,  60f * speedMultiplier) },
                onStop  = { viewModel.stop() }
            )
            Joystick(
                onDrive   = { linear, angular ->
                    viewModel.drive(linear * speedMultiplier, angular * speedMultiplier)
                },
                onRelease = { viewModel.stop() }
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                FilledTonalButton(
                    onClick  = { viewModel.stop() },
                    modifier = Modifier.width(88.dp),
                    colors   = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor   = MaterialTheme.colorScheme.onErrorContainer
                    )
                ) {
                    Icon(
                        imageVector        = Icons.Default.Stop,
                        contentDescription = null,
                        modifier           = Modifier.size(32.dp)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                TurnButton(
                    icon    = Icons.Default.RotateRight,
                    label   = "Right",
                    onDrive = { viewModel.drive(0f, -60f * speedMultiplier) },
                    onStop  = { viewModel.stop() }
                )
            }
        }

    }
}

// ---------------------------------------------------------------------------
// Camera view: placeholder o frame MJPEG decodificato
// ---------------------------------------------------------------------------

@Composable
private fun CameraView(
    isStreaming : Boolean,
    frame       : android.graphics.Bitmap?,
    streamError : String?,
    modifier    : Modifier = Modifier
) {
    Box(
        modifier         = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        if (isStreaming) {
            val imageBitmap = remember(frame) { frame?.asImageBitmap() }
            if (imageBitmap != null) {
                Image(
                    bitmap             = imageBitmap,
                    contentDescription = "Misty camera stream",
                    contentScale       = ContentScale.Fit,
                    modifier           = Modifier.fillMaxSize()
                )
            } else {
                // In attesa del primo frame (i 2s di delay sono inclusi qui)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text  = "Connecting to stream",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                }
            }
        } else if (streamError != null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier            = Modifier.padding(16.dp)
            ) {
                Icon(
                    imageVector        = Icons.Default.VideocamOff,
                    contentDescription = null,
                    modifier           = Modifier.size(40.dp),
                    tint               = MaterialTheme.colorScheme.error.copy(alpha = 0.8f)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text      = streamError,
                    style     = MaterialTheme.typography.bodySmall,
                    color     = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector        = Icons.Default.Videocam,
                    contentDescription = null,
                    modifier           = Modifier.size(52.dp),
                    tint               = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text  = "Tap Camera to start stream",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Tasto di rotazione (premi e tieni = ruota; rilascia = stop)
// ---------------------------------------------------------------------------

@Composable
private fun TurnButton(
    icon   : ImageVector,
    label  : String,
    onDrive: () -> Unit,
    onStop : () -> Unit
) {
    val latestOnDrive = rememberUpdatedState(onDrive)
    val latestOnStop  = rememberUpdatedState(onStop)

    Box(
        modifier = Modifier
            .size(88.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        latestOnDrive.value()
                        tryAwaitRelease()
                        latestOnStop.value()
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector        = icon,
                contentDescription = label,
                tint               = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier           = Modifier.size(30.dp)
            )
            Text(
                text  = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Joystick virtuale
// Y su  (offset negativo) â†’ linearVelocity  positiva (+100) = avanti
// Y giù (offset positivo) â†’ linearVelocity  negativa (-100) = indietro
// X dx  (offset positivo) â†’ angularVelocity negativa (-100) = gira a destra
// X sx  (offset negativo) â†’ angularVelocity positiva (+100) = gira a sinistra
// ---------------------------------------------------------------------------

@Composable
private fun Joystick(
    onDrive  : (linearVelocity: Float, angularVelocity: Float) -> Unit,
    onRelease: () -> Unit
) {
    val outerRadiusDp    = 80.dp
    val thumbRadiusDp    = 28.dp
    val density          = LocalDensity.current
    val maxOffsetPx      = with(density) { (outerRadiusDp - thumbRadiusDp).toPx() }
    // rememberUpdatedState: pointerInput(Unit) non si ricompone al cambio di speedMultiplier,
    // quindi le lambda verrebbero catturate stale senza questo wrapper.
    val latestOnDrive    = rememberUpdatedState(onDrive)
    val latestOnRelease  = rememberUpdatedState(onRelease)

    var thumbOffset by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = Modifier
            .size(outerRadiusDp * 2)
            .background(color = MaterialTheme.colorScheme.surfaceVariant, shape = CircleShape)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd    = { thumbOffset = Offset.Zero; latestOnRelease.value() },
                    onDragCancel = { thumbOffset = Offset.Zero; latestOnRelease.value() }
                ) { change, dragAmount ->
                    change.consume()
                    val candidate = thumbOffset + dragAmount
                    val distance  = candidate.getDistance()
                    thumbOffset = if (distance <= maxOffsetPx) candidate
                                  else candidate / distance * maxOffsetPx
                    latestOnDrive.value(
                        -(thumbOffset.y / maxOffsetPx) * 100f,
                        -(thumbOffset.x / maxOffsetPx) * 100f
                    )
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .background(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f), shape = CircleShape)
        )
        Box(
            modifier = Modifier
                .offset { IntOffset(thumbOffset.x.roundToInt(), thumbOffset.y.roundToInt()) }
                .size(thumbRadiusDp * 2)
                .background(color = MaterialTheme.colorScheme.primary, shape = CircleShape)
        )
    }
}
