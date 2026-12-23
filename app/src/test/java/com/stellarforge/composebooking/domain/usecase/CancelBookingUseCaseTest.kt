package com.stellarforge.composebooking.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.stellarforge.composebooking.domain.repository.AppointmentRepository
import com.stellarforge.composebooking.utils.Result
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * Unit tests for [CancelBookingUseCase].
 *
 * The use case must cancel through the single atomic repository call, so the appointment
 * and its slot blocks are always deleted together.
 */
class CancelBookingUseCaseTest {

    private val mockApptRepo = mockk<AppointmentRepository>()
    private val useCase = CancelBookingUseCase(mockApptRepo)

    @Test
    fun `invoke - success - cancels through the single atomic call`() = runTest {
        coEvery { mockApptRepo.cancelAppointmentAndSlots("appt1") } returns Result.Success(Unit)

        val result = useCase("appt1")

        assertThat(result).isInstanceOf(Result.Success::class.java)
        coVerify(exactly = 1) { mockApptRepo.cancelAppointmentAndSlots("appt1") }
    }

    @Test
    fun `invoke - repository fails - returns Error with a user-facing message`() = runTest {
        val failure = Exception("batch rejected")
        coEvery { mockApptRepo.cancelAppointmentAndSlots("appt1") } returns Result.Error(failure)

        val result = useCase("appt1")

        assertThat(result).isInstanceOf(Result.Error::class.java)
        val error = result as Result.Error
        assertThat(error.exception).isSameInstanceAs(failure)
        assertThat(error.message).isEqualTo("Could not cancel booking. Please try again.")
    }

    @Test
    fun `invoke - blank id - returns Error without calling the repository`() = runTest {
        val result = useCase("  ")

        assertThat(result).isInstanceOf(Result.Error::class.java)
        coVerify(exactly = 0) { mockApptRepo.cancelAppointmentAndSlots(any()) }
    }
}
