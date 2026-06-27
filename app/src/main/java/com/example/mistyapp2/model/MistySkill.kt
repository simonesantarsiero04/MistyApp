package com.example.mistyapp2.model

// Modello di dominio che rappresenta una skill installata su Misty
data class MistySkill(
    val name: String,
    val uniqueId: String,
    val description: String? = null
)
