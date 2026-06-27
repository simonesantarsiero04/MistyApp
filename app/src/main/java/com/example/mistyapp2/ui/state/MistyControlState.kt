package com.example.mistyapp2.ui.state

import com.example.mistyapp2.model.MistyAction
import com.example.mistyapp2.model.MistySkill

// Stato del pannello di controllo, osservato da ControlActivity tramite StateFlow

data class MistyControlState(
    val batteryLevel      : Float = 0f,
    val serialNumber      : String = "",
    val robotVersion      : String = "",
    val skills            : List<MistySkill> = emptyList(),
    val images            : List<String> = emptyList(),
    val actions           : List<MistyAction> = emptyList(),
    val isLoadingSkills   : Boolean = false,
    val isLoadingImages   : Boolean = false,
    val isLoadingActions  : Boolean = false,
    val commandError      : String? = null,
    val isFlashlightOn    : Boolean = false,
    val isCameraStreaming  : Boolean = false,
    val videoStreamUrl    : String = "",
    // ID della skill attualmente in esecuzione; null = nessuna skill attiva
    val runningSkillId    : String? = null,
    val isConnectedToSensors: Boolean = false,
    // Stato corrente di ogni bump sensor: chiave = sensorId dalla API ("bfl","bfr","brl","brr")
    val bumpSensors       : Map<String, Boolean> = mapOf(
        "bfl" to false, "bfr" to false,
        "brl" to false, "brr" to false
    ),
    // Stato corrente di ogni touch sensor capacitivo
    val touchSensors      : Map<String, Boolean> = mapOf(
        "HeadFront" to false, "Chin"      to false,
        "HeadLeft"  to false, "HeadRight" to false,
        "HeadBack"  to false, "Scruff"    to false
    )
)
