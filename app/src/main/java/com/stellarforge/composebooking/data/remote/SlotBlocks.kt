package com.stellarforge.composebooking.data.remote

import com.stellarforge.composebooking.utils.BusinessConstants
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Splits a booking into fixed-size time blocks with deterministic document IDs.
 *
 * Every block a booking covers gets one document in 'bookedSlots' whose ID is
 * derived from the owner and the block start (e.g. `ownerId_20261221_1015`).
 * Two bookings that overlap therefore always try to write at least one document
 * with the same ID, which lets the database reject the second one.
 */
object SlotBlocks {

    private val idFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmm")

    /**
     * Returns the start of every block covered by [start] + [durationMinutes].
     * The first block is aligned down to the grid, so a booking that starts
     * between two grid points still claims the block it starts in.
     */
    fun blockStarts(
        start: LocalDateTime,
        durationMinutes: Int,
        intervalMinutes: Int = BusinessConstants.SLOT_INTERVAL_MINUTES
    ): List<LocalDateTime> {
        require(durationMinutes > 0) { "durationMinutes must be positive" }
        require(intervalMinutes > 0) { "intervalMinutes must be positive" }

        val end = start.plusMinutes(durationMinutes.toLong())
        val minuteOfDay = start.hour * 60 + start.minute
        val alignedMinute = minuteOfDay - (minuteOfDay % intervalMinutes)
        var blockStart = start.toLocalDate().atStartOfDay().plusMinutes(alignedMinute.toLong())

        val blocks = mutableListOf<LocalDateTime>()
        while (blockStart < end) {
            blocks.add(blockStart)
            blockStart = blockStart.plusMinutes(intervalMinutes.toLong())
        }
        return blocks
    }

    /** Deterministic Firestore document ID for the block that starts at [blockStart]. */
    fun documentId(ownerId: String, blockStart: LocalDateTime): String =
        "${ownerId}_${blockStart.format(idFormatter)}"
}
