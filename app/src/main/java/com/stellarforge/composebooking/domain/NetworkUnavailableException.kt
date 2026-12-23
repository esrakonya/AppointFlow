package com.stellarforge.composebooking.domain

/**
 * Thrown when a request could not reach the server, for example because the
 * device is offline. Lets the UI show a connection message without depending
 * on Firebase exception types.
 */
class NetworkUnavailableException(
    cause: Throwable? = null
) : Exception("The server could not be reached.", cause)
