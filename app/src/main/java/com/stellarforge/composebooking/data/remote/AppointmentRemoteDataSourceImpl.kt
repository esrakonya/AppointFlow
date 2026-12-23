package com.stellarforge.composebooking.data.remote

import com.google.firebase.Timestamp
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.stellarforge.composebooking.data.model.Appointment
import com.stellarforge.composebooking.data.model.BookedSlot
import com.stellarforge.composebooking.domain.SlotAlreadyBookedException
import com.stellarforge.composebooking.utils.BusinessConstants
import com.stellarforge.composebooking.utils.FirebaseConstants
import com.stellarforge.composebooking.utils.Result
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import timber.log.Timber
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Date
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

/**
 * Concrete implementation of [AppointmentRemoteDataSource] using Cloud Firestore.
 *
 * Responsibilities:
 * - Handles raw CRUD operations for the 'appointments' collection.
 * - **Atomic Booking:** Uses a Firestore transaction to create an Appointment together with
 *   its time-block documents, and rejects the booking if any block is already taken.
 * - **Real-time Data:** Provides a reactive stream of user bookings.
 *
 * @param firestore The Firestore instance injected via Hilt.
 */
class AppointmentRemoteDataSourceImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : AppointmentRemoteDataSource {

    private val appointmentsCollection: CollectionReference = firestore.collection(FirebaseConstants.APPOINTMENTS_COLLECTION)
    private val slotsCollection: CollectionReference = firestore.collection(FirebaseConstants.BOOKED_SLOTS_COLLECTION)

    override suspend fun getAppointmentsForDate(
        ownerId: String,
        date: LocalDate
    ): Result<List<Appointment>> {
        return try {
            val zoneId = ZoneId.systemDefault()
            val startInstant = date.atStartOfDay(zoneId).toInstant()
            val endInstant = date.atTime(LocalTime.MAX).atZone(zoneId).toInstant()
            val startTimestamp = Timestamp(startInstant.epochSecond, startInstant.nano)
            val endTimestamp = Timestamp(endInstant.epochSecond, endInstant.nano)

            val snapshot = appointmentsCollection
                .whereEqualTo("ownerId", ownerId)
                .whereGreaterThanOrEqualTo("appointmentDateTime", startTimestamp)
                .whereLessThanOrEqualTo("appointmentDateTime", endTimestamp)
                .get()
                .await()

            val appointments = snapshot.documents.mapNotNull { doc ->
                doc.toObject(Appointment::class.java)?.copy(id = doc.id)
            }
            Result.Success(appointments)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.Error(e, "Failed to fetch appointments.")
        }
    }

    override fun getMyBookingsStream(userId: String): Flow<Result<List<Appointment>>> = callbackFlow {
        val listenerRegistration = appointmentsCollection
            .whereEqualTo("userId", userId)
            .orderBy("appointmentDateTime", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(Result.Error(error, "Failed to fetch my bookings."))
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    try {
                        val bookings = snapshot.documents.mapNotNull { doc ->
                            doc.toObject(Appointment::class.java)?.copy(id = doc.id)
                        }
                        trySend(Result.Success(bookings))
                    } catch (e: Exception) {
                        trySend(Result.Error(e, "Error processing booking data."))
                    }
                }
            }
        awaitClose { listenerRegistration.remove() }
    }

    /**
     * Deletes the appointment and all of its 'bookedSlots' blocks in a single batch.
     *
     * The batch is atomic: if any delete is rejected (for example by the security rules),
     * nothing is deleted, so an appointment never stays without its blocks or the other way round.
     */
    override suspend fun cancelAppointmentAndSlots(appointmentId: String): Result<Unit> {
        return try {
            val blocks = slotsCollection
                .whereEqualTo("appointmentId", appointmentId)
                .get()
                .await()

            val batch = firestore.batch()
            blocks.documents.forEach { batch.delete(it.reference) }
            batch.delete(appointmentsCollection.document(appointmentId))
            batch.commit().await()

            Result.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Error cancelling appointment with ID: $appointmentId")
            Result.Error(e, "Failed to cancel appointment.")
        }
    }

    /**
     * Saves the appointment and one 'bookedSlots' document per time block in a single transaction.
     *
     * Block documents use deterministic IDs (see [SlotBlocks]). Inside the transaction every block
     * is read first; if any of them already exists the transaction is aborted with
     * [SlotAlreadyBookedException]. Because Firestore transactions retry when a document they read
     * is changed concurrently, two customers racing for the same time cannot both succeed.
     * The security rules reject overwriting an existing block as a second line of defense.
     */
    override suspend fun createAppointmentAndSlot(
        appointment: Appointment,
        slot: BookedSlot
    ): Result<Unit> {
        return try {
            val appointmentRef = appointmentsCollection.document()
            val appointmentId = appointmentRef.id

            val zoneId = ZoneId.systemDefault()
            val start = slot.startTime.toDate().toInstant().atZone(zoneId).toLocalDateTime()
            val blocks = SlotBlocks.blockStarts(start, appointment.durationMinutes)
            val blockRefs = blocks.map { slotsCollection.document(SlotBlocks.documentId(appointment.ownerId, it)) }

            firestore.runTransaction { transaction ->
                // All reads must happen before any write in a Firestore transaction.
                if (blockRefs.any { transaction.get(it).exists() }) {
                    throw SlotAlreadyBookedException()
                }

                transaction.set(appointmentRef, appointment.copy(id = appointmentId))
                blocks.zip(blockRefs).forEach { (blockStart, ref) ->
                    val blockEnd = blockStart.plusMinutes(BusinessConstants.SLOT_INTERVAL_MINUTES.toLong())
                    transaction.set(
                        ref,
                        slot.copy(
                            id = ref.id,
                            appointmentId = appointmentId,
                            ownerId = appointment.ownerId,
                            startTime = Timestamp(Date.from(blockStart.atZone(zoneId).toInstant())),
                            endTime = Timestamp(Date.from(blockEnd.atZone(zoneId).toInstant()))
                        )
                    )
                }
                null
            }.await()

            Result.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val slotTaken = generateSequence<Throwable>(e) { it.cause }
                .firstOrNull { it is SlotAlreadyBookedException }
            if (slotTaken != null) {
                Timber.w("Booking rejected: one of the requested time blocks is already taken.")
                Result.Error(slotTaken as SlotAlreadyBookedException, "Selected time slot is no longer available.")
            } else {
                Timber.e(e, "Failed to create appointment and slot in a transaction.")
                Result.Error(e.mapNetworkError(), "Error creating appointment.")
            }
        }
    }
}
