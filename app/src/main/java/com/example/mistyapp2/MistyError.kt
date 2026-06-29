package com.example.mistyapp2

import kotlinx.coroutines.TimeoutCancellationException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

fun Throwable.toUserMessage(): String = when (this) {
    is TimeoutCancellationException -> "Timeout: no response from Misty"
    is UnknownHostException         -> "Cannot reach Misty: host not found"
    is ConnectException             -> "Cannot reach Misty: connection refused"
    is SocketTimeoutException       -> "Connection to Misty timed out"
    else                            -> message?.takeIf { it.isNotBlank() } ?: "Unexpected error"
}
