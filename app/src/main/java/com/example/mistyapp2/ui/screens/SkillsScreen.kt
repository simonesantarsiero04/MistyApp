package com.example.mistyapp2.ui.screens

import com.example.mistyapp2.model.MistySkill
import com.example.mistyapp2.ui.viewmodel.MistyViewModel

// Pattern: Observer — raccoglie MistyControlState per mostrare e controllare le skill di Misty

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun SkillsScreen(viewModel: MistyViewModel) {
    val controlState by viewModel.controlState.collectAsState()

    LaunchedEffect(Unit) { viewModel.loadSkills() }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header con titolo e pulsante Reload
        SkillsHeader(
            isLoading = controlState.isLoadingSkills,
            onReload  = { viewModel.loadSkills() },
            onStopAll = { viewModel.cancelAllSkills() }
        )

        when {
            // Caricamento in corso al primo avvio (lista ancora vuota)
            controlState.isLoadingSkills && controlState.skills.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }

            // Nessuna skill trovata
            controlState.skills.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text  = "No skills found on Misty.\nTap Reload to try again.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Lista skill
            else -> {
                LazyColumn(
                    modifier            = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding      = androidx.compose.foundation.layout.PaddingValues(vertical = 12.dp)
                ) {
                    items(
                        items = controlState.skills,
                        key   = { it.uniqueId }
                    ) { skill ->
                        SkillItem(
                            skill          = skill,
                            runningSkillId = controlState.runningSkillId,
                            onRun          = { viewModel.runSkill(skill.uniqueId) },
                            onStop         = { viewModel.cancelSkill(skill.uniqueId) }
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Header
// ---------------------------------------------------------------------------

@Composable
private fun SkillsHeader(isLoading: Boolean, onReload: () -> Unit, onStopAll: () -> Unit) {
    Row(
        modifier              = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment     = Alignment.CenterVertically
    ) {
        Text(
            text       = "Installed Skills",
            style      = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = onStopAll,
                colors  = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                )
            ) { Text("Stop All") }
            if (isLoading) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            } else {
                TextButton(onClick = onReload) { Text("Reload") }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Riga singola skill
// ---------------------------------------------------------------------------

// "followHuman" â†’ "Follow Human", "MeetMistySkill" â†’ "Meet Misty Skill"
private fun String.toDisplayName(): String =
    replace(Regex("(?<=[a-z])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])"), " ")
        .replaceFirstChar { it.uppercase() }
        .trim()

@Composable
private fun SkillItem(
    skill          : MistySkill,
    runningSkillId : String?,
    onRun          : () -> Unit,
    onStop         : () -> Unit
) {
    val isRunning  = skill.uniqueId == runningSkillId
    val isDisabled = runningSkillId != null && !isRunning

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors   = if (isRunning)
            CardDefaults.cardColors(containerColor = Color(0xFFC8E6C9))
        else
            CardDefaults.cardColors()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Text(
                text       = skill.name.toDisplayName(),
                style      = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines   = 1,
                overflow   = TextOverflow.Ellipsis,
                color      = if (isDisabled)
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                else
                    Color.Unspecified
            )
            val subtitle = skill.description?.takeIf { it.isNotBlank() } ?: skill.uniqueId
            Text(
                text     = subtitle,
                style    = MaterialTheme.typography.bodySmall,
                color    = if (isDisabled)
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                else
                    MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                if (isRunning) {
                    Button(
                        onClick        = onStop,
                        colors         = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor   = MaterialTheme.colorScheme.onError
                        ),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            horizontal = 10.dp, vertical = 6.dp
                        )
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = "Stop", modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Stop", style = MaterialTheme.typography.labelMedium)
                    }
                } else {
                    OutlinedButton(
                        onClick        = onRun,
                        enabled        = !isDisabled,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            horizontal = 10.dp, vertical = 6.dp
                        )
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Run", modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Run", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
