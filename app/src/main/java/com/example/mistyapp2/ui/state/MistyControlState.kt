package com.example.mistyapp2.ui.state

import com.example.mistyapp2.model.MistySkill

// Stato della schermata Drive (solo DriveScreen lo osserva)
data class MistyDriveState(
    val isCameraStreaming: Boolean = false,
    val isFlashlightOn   : Boolean = false
)

// Stato delle skill installate (solo SkillsScreen lo osserva)
data class MistySkillsState(
    val skills         : List<MistySkill> = emptyList(),
    val isLoadingSkills: Boolean          = false,
    val runningSkillId : String?          = null
)

// Stato dei sensori live (solo OtherScreen lo osserva)
data class MistySensorState(
    val isConnectedToSensors: Boolean              = false,
    val bumpSensors          : Map<String, Boolean> = mapOf(
        "bfl" to false, "bfr" to false,
        "brl" to false, "brr" to false
    ),
    val touchSensors         : Map<String, Boolean> = mapOf(
        "HeadFront" to false, "Chin"      to false,
        "HeadLeft"  to false, "HeadRight" to false,
        "HeadBack"  to false, "Scruff"    to false
    )
)

// Informazioni di sistema del robot (solo OptionsOverlay in ControlActivity lo osserva)
data class MistySystemState(
    val batteryLevel : Float  = 0f,
    val serialNumber : String = "",
    val robotVersion : String = ""
)
