package com.example.mistyapp2.command

// Pattern: Command — interfaccia base e tipi condivisi da tutti i comandi REST

interface MistyCommand {
    val endpoint: String
    val method: HttpMethod
    // Per POST restituisce il corpo JSON; per GET restituisce i query param (può essere vuoto)
    fun toBody(): Map<String, Any>
}

enum class HttpMethod { GET, POST, DELETE }

enum class ArmSide { LEFT, RIGHT }
