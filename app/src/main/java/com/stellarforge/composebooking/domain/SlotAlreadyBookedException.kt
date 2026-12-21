package com.stellarforge.composebooking.domain

/**
 * Thrown when a booking cannot be saved because at least one of the requested
 * time blocks was taken by another booking in the meantime.
 */
class SlotAlreadyBookedException(
    message: String = "The selected time slot is no longer available."
) : Exception(message)
