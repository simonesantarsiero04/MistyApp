package com.example.mistyapp2.model

// name = "hug", "hi" ecc. — nome esatto richiesto da POST /api/actions/start
data class MistyAction(val name: String, val label: String)
