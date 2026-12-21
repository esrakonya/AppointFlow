package com.stellarforge.composebooking.data.remote

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDateTime

/**
 * Unit tests for [SlotBlocks].
 *
 * Overlapping bookings must always produce at least one identical document ID,
 * otherwise the database cannot detect the conflict.
 */
class SlotBlocksTest {

    private val day = LocalDateTime.of(2026, 12, 21, 0, 0)
    private fun at(hour: Int, minute: Int) = day.withHour(hour).withMinute(minute)

    @Test
    fun `duration that fits the grid exactly - one block per interval`() {
        val blocks = SlotBlocks.blockStarts(at(10, 0), durationMinutes = 45, intervalMinutes = 15)

        assertThat(blocks).containsExactly(at(10, 0), at(10, 15), at(10, 30)).inOrder()
    }

    @Test
    fun `duration that does not fit the grid - last partial block is included`() {
        val blocks = SlotBlocks.blockStarts(at(10, 0), durationMinutes = 40, intervalMinutes = 15)

        assertThat(blocks).containsExactly(at(10, 0), at(10, 15), at(10, 30)).inOrder()
    }

    @Test
    fun `start between grid points - first block is aligned down`() {
        val blocks = SlotBlocks.blockStarts(at(10, 5), durationMinutes = 15, intervalMinutes = 15)

        assertThat(blocks).containsExactly(at(10, 0), at(10, 15)).inOrder()
    }

    @Test
    fun `overlapping bookings share at least one document id`() {
        val owner = "owner1"
        val first = SlotBlocks.blockStarts(at(10, 0), 45, 15).map { SlotBlocks.documentId(owner, it) }
        val second = SlotBlocks.blockStarts(at(10, 30), 30, 15).map { SlotBlocks.documentId(owner, it) }

        assertThat(first.intersect(second.toSet())).containsExactly("owner1_20261221_1030")
    }

    @Test
    fun `back to back bookings do not share any document id`() {
        val owner = "owner1"
        val first = SlotBlocks.blockStarts(at(10, 0), 45, 15).map { SlotBlocks.documentId(owner, it) }
        val second = SlotBlocks.blockStarts(at(10, 45), 30, 15).map { SlotBlocks.documentId(owner, it) }

        assertThat(first.intersect(second.toSet())).isEmpty()
    }

    @Test
    fun `document id contains owner, date and time`() {
        assertThat(SlotBlocks.documentId("abc123", at(9, 5))).isEqualTo("abc123_20261221_0905")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `non positive duration is rejected`() {
        SlotBlocks.blockStarts(at(10, 0), durationMinutes = 0)
    }
}
