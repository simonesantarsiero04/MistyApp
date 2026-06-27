package com.example.mistyapp2.ui.screens

import com.example.mistyapp2.command.ArmSide
import com.example.mistyapp2.model.MistyAction
import com.example.mistyapp2.ui.viewmodel.MistyViewModel

// Pattern: Observer — raccoglie MistyControlState per aggiornare l'UI in tempo reale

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

// Azioni testate e confermate — nome esatto per POST /api/actions/start
private val defaultActions = listOf(
    MistyAction("body-reset",              "Body Reset"),
    MistyAction("hi",                      "Hi"),
    MistyAction("love",                    "Love"),
    MistyAction("look-right",              "Look Right"),
    MistyAction("look-left",               "Look Left"),
    MistyAction("head-nod-slow",           "Head Nod Slow"),
    MistyAction("listen",                  "Listen"),
    MistyAction("mad",                     "Mad"),
    MistyAction("hug",                     "Hug"),
    MistyAction("party",                   "Party"),
    MistyAction("sleep",                   "Sleep"),
    MistyAction("suspicious",              "Suspicious"),
    MistyAction("think",                   "Think"),
    MistyAction("cute",                    "Cute"),
    MistyAction("check-surroundings-slow", "Check Surroundings"),
    MistyAction("concerned",               "Concerned")
)

@Composable
fun ActionsScreen(viewModel: MistyViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LEDSection(viewModel)
        HeadSection(viewModel)
        ArmsSection(viewModel)
        ActionsSection(onRun = { name -> viewModel.runAction(name) })
    }
}

// ---------------------------------------------------------------------------
// LED Color
// ---------------------------------------------------------------------------

@Composable
private fun LEDSection(viewModel: MistyViewModel) {
    var r by remember { mutableFloatStateOf(255f) }
    var g by remember { mutableFloatStateOf(255f) }
    var b by remember { mutableFloatStateOf(255f) }

    SectionCard(title = "LED Color") {
        // Anteprima colore in tempo reale
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(red = r / 255f, green = g / 255f, blue = b / 255f))
        )
        Spacer(modifier = Modifier.height(8.dp))

        SliderRow(label = "R", value = r, range = 0f..255f, onValueChange = { r = it })
        SliderRow(label = "G", value = g, range = 0f..255f, onValueChange = { g = it })
        SliderRow(label = "B", value = b, range = 0f..255f, onValueChange = { b = it })

        Spacer(modifier = Modifier.height(4.dp))
        Button(
            onClick  = { viewModel.changeLED(r.toInt(), g.toInt(), b.toInt()) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Apply") }
    }
}

// ---------------------------------------------------------------------------
// Head
// ---------------------------------------------------------------------------

@Composable
private fun HeadSection(viewModel: MistyViewModel) {
    var pitch by remember { mutableFloatStateOf(0f) }
    var roll  by remember { mutableFloatStateOf(0f) }
    var yaw   by remember { mutableFloatStateOf(0f) }

    SectionCard(title = "Head") {
        // Range ufficiali Misty: pitch -40Â°..26Â°, roll -40Â°..40Â°, yaw -81Â°..81Â°
        SliderRow(label = "Pitch", value = pitch, range = -40f..26f,  onValueChange = { pitch = it })
        SliderRow(label = "Roll",  value = roll,  range = -40f..40f,  onValueChange = { roll  = it })
        SliderRow(label = "Yaw",   value = yaw,   range = -81f..81f,  onValueChange = { yaw   = it })

        Spacer(modifier = Modifier.height(4.dp))
        Button(
            onClick  = { viewModel.moveHead(pitch, roll, yaw) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Move Head") }
    }
}

// ---------------------------------------------------------------------------
// Arms
// ---------------------------------------------------------------------------

@Composable
private fun ArmsSection(viewModel: MistyViewModel) {
    var leftPos  by remember { mutableFloatStateOf(0f) }
    var rightPos by remember { mutableFloatStateOf(0f) }

    SectionCard(title = "Arms") {
        // Range ufficiale Misty: -29Â° (alto) .. 90Â° (basso)
        SliderRow(label = "Left Arm",  value = leftPos,  range = -29f..90f, onValueChange = { leftPos  = it })
        SliderRow(label = "Right Arm", value = rightPos, range = -29f..90f, onValueChange = { rightPos = it })

        Spacer(modifier = Modifier.height(4.dp))
        Button(
            onClick  = {
                viewModel.moveArm(ArmSide.LEFT,  leftPos)
                viewModel.moveArm(ArmSide.RIGHT, rightPos)
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Move Arms") }
    }
}

// ---------------------------------------------------------------------------
// Actions — lista hardcoded con nomi testati su Misty
// ---------------------------------------------------------------------------

@Composable
private fun ActionsSection(onRun: (String) -> Unit) {
    SectionCard(title = "Actions") {
        defaultActions.chunked(2).forEach { pair ->
            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pair.forEach { action ->
                    OutlinedButton(
                        onClick  = { onRun(action.name) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text      = action.label,
                            style     = MaterialTheme.typography.labelMedium,
                            maxLines  = 1,
                            overflow  = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

// ---------------------------------------------------------------------------
// Helpers locali
// ---------------------------------------------------------------------------

@Composable
private fun SliderRow(
    label         : String,
    value         : Float,
    range         : ClosedFloatingPointRange<Float>,
    onValueChange : (Float) -> Unit
) {
    Row(
        modifier          = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text     = label,
            style    = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.width(64.dp)
        )
        Slider(
            value         = value,
            onValueChange = onValueChange,
            valueRange    = range,
            modifier      = Modifier.weight(1f)
        )
        Text(
            text      = "${value.roundToInt()}",
            style     = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.End,
            modifier  = Modifier.width(36.dp)
        )
    }
}
