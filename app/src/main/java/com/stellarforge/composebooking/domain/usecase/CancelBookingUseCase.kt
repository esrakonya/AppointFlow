package com.stellarforge.composebooking.domain.usecase

import com.stellarforge.composebooking.domain.repository.AppointmentRepository
import com.stellarforge.composebooking.utils.Result
import timber.log.Timber
import javax.inject.Inject

/**
 * Cancels a booking.
 *
 * The appointment and its time slot blocks are deleted together in one atomic batch
 * (see [AppointmentRepository.cancelAppointmentAndSlots]), so a failure can never leave
 * an appointment without its blocks or blocks without their appointment.
 */
class CancelBookingUseCase @Inject constructor(
    private val appointmentRepository: AppointmentRepository
) {
    /**
     * @param appointmentId The unique document ID of the appointment to cancel.
     * @return [Result.Success] if the booking was cancelled, or [Result.Error] if nothing was deleted.
     */
    suspend operator fun invoke(appointmentId: String): Result<Unit> {
        if (appointmentId.isBlank()) {
            return Result.Error(IllegalArgumentException("Appointment ID cannot be blank."))
        }
        Timber.d("Attempting to cancel booking for appointment ID: $appointmentId")

        return when (val result = appointmentRepository.cancelAppointmentAndSlots(appointmentId)) {
            is Result.Error -> {
                Timber.e(result.exception, "Failed to cancel booking for appointment ID: $appointmentId")
                Result.Error(result.exception, "Could not cancel booking. Please try again.")
            }
            else -> {
                Timber.i("Successfully cancelled booking for appointment ID: $appointmentId")
                result
            }
        }
    }
}
