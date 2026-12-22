package com.stellarforge.composebooking.data.remote

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.stellarforge.composebooking.data.model.Appointment
import com.stellarforge.composebooking.data.model.BookedSlot
import com.stellarforge.composebooking.domain.SlotAlreadyBookedException
import com.stellarforge.composebooking.utils.FirebaseConstants
import com.stellarforge.composebooking.utils.Result
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Date
import java.util.UUID

/**
 * Integration tests for the booking transaction in [AppointmentRemoteDataSourceImpl].
 *
 * Runs the real data source code against the local Firebase emulators (Auth + Firestore)
 * with the security rules from `firestore.rules`. Nothing is written to a real project.
 *
 * Run with the emulators started from the project root:
 * firebase emulators:exec --only auth,firestore --project demo-appointflow "./gradlew connectedDebugAndroidTest"
 */
@RunWith(AndroidJUnit4::class)
class BookingConcurrencyEmulatorTest {

    private companion object {
        // 10.0.2.2 is the host machine as seen from the Android emulator
        const val EMULATOR_HOST = "10.0.2.2"
        const val AUTH_PORT = 9099
        const val FIRESTORE_PORT = 8085
        const val PROJECT_ID = "demo-appointflow"
        const val OWNER_ID = "owner-under-test"
    }

    /** One signed-in customer with their own Firebase app instance, like a separate device. */
    private class Customer(val uid: String, val firestore: FirebaseFirestore) {
        val appointments = AppointmentRemoteDataSourceImpl(firestore)
    }

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val apps = mutableListOf<FirebaseApp>()

    // Each test uses its own day so tests never see each other's bookings
    private val day: LocalDate = LocalDate.of(2030, 1, 1).plusDays((0L..3000L).random())

    @After
    fun tearDown() {
        apps.forEach { it.delete() }
    }

    private suspend fun newCustomer(): Customer {
        val options = FirebaseOptions.Builder()
            .setProjectId(PROJECT_ID)
            .setApplicationId("1:000000000000:android:0000000000000000")
            .setApiKey("fake-api-key-for-emulator")
            .build()
        val app = FirebaseApp.initializeApp(context, options, "customer-${UUID.randomUUID()}")
        apps += app

        val auth = FirebaseAuth.getInstance(app).apply { useEmulator(EMULATOR_HOST, AUTH_PORT) }
        val firestore = FirebaseFirestore.getInstance(app).apply { useEmulator(EMULATOR_HOST, FIRESTORE_PORT) }

        val email = "customer-${UUID.randomUUID()}@example.com"
        val uid = auth.createUserWithEmailAndPassword(email, "password123").await().user!!.uid
        return Customer(uid, firestore)
    }

    private fun timestamp(time: LocalTime): Timestamp =
        Timestamp(Date.from(LocalDateTime.of(day, time).atZone(ZoneId.systemDefault()).toInstant()))

    private suspend fun Customer.book(start: LocalTime, durationMinutes: Int): Result<Unit> {
        val appointment = Appointment(
            ownerId = OWNER_ID,
            userId = uid,
            serviceId = "service-1",
            serviceName = "Haircut",
            durationMinutes = durationMinutes,
            appointmentDateTime = timestamp(start),
            customerName = "Test Customer",
            customerPhone = "5550000000"
        )
        val slot = BookedSlot(
            userId = uid,
            startTime = timestamp(start),
            endTime = timestamp(start.plusMinutes(durationMinutes.toLong()))
        )
        return appointments.createAppointmentAndSlot(appointment, slot)
    }

    private suspend fun Customer.myAppointmentIds(): List<String> =
        firestore.collection(FirebaseConstants.APPOINTMENTS_COLLECTION)
            .whereEqualTo("userId", uid)
            .get().await()
            .documents.map { it.id }

    private fun Result<Unit>.isSlotTaken() =
        this is Result.Error && exception is SlotAlreadyBookedException

    @Test
    fun twoCustomersBookingTheSameTimeAtOnce_exactlyOneSucceeds() = runBlocking {
        val alice = newCustomer()
        val bob = newCustomer()

        val results = listOf(
            async { alice.book(LocalTime.of(10, 0), 45) },
            async { bob.book(LocalTime.of(10, 0), 45) }
        ).awaitAll()

        assertEquals("exactly one booking must succeed: $results", 1, results.count { it is Result.Success })
        assertEquals("the other must be rejected as taken: $results", 1, results.count { it.isSlotTaken() })
    }

    @Test
    fun overlappingBooking_isRejected_andNoAppointmentIsSaved() = runBlocking {
        val alice = newCustomer()
        val bob = newCustomer()

        assertTrue(alice.book(LocalTime.of(11, 0), 45) is Result.Success)
        val result = bob.book(LocalTime.of(11, 30), 30)

        assertTrue("expected SlotAlreadyBookedException, got $result", result.isSlotTaken())
        assertTrue("rejected booking must not leave an appointment", bob.myAppointmentIds().isEmpty())
    }

    @Test
    fun backToBackBookings_areBothAccepted() = runBlocking {
        val alice = newCustomer()
        val bob = newCustomer()

        assertTrue(alice.book(LocalTime.of(13, 0), 45) is Result.Success)
        val result = bob.book(LocalTime.of(13, 45), 30)

        assertTrue("expected success, got $result", result is Result.Success)
    }

    @Test
    fun cancelledBooking_freesTheTimeForSomeoneElse() = runBlocking {
        val alice = newCustomer()
        val bob = newCustomer()

        assertTrue(alice.book(LocalTime.of(15, 0), 30) is Result.Success)
        val appointmentId = alice.myAppointmentIds().single()

        assertTrue(alice.appointments.cancelAppointmentAndSlots(appointmentId) is Result.Success)

        val result = bob.book(LocalTime.of(15, 0), 30)
        assertTrue("expected success after cancellation, got $result", result is Result.Success)
    }

    @Test
    fun cancelledBooking_removesTheAppointmentAndAllItsBlocks() = runBlocking {
        val alice = newCustomer()

        // 45 minutes -> three 15-minute blocks
        assertTrue(alice.book(LocalTime.of(16, 0), 45) is Result.Success)
        val appointmentId = alice.myAppointmentIds().single()
        assertEquals(3, alice.blockCount(appointmentId))

        assertTrue(alice.appointments.cancelAppointmentAndSlots(appointmentId) is Result.Success)

        assertTrue(alice.myAppointmentIds().isEmpty())
        assertEquals(0, alice.blockCount(appointmentId))
    }

    private suspend fun Customer.blockCount(appointmentId: String): Int =
        firestore.collection(FirebaseConstants.BOOKED_SLOTS_COLLECTION)
            .whereEqualTo("appointmentId", appointmentId)
            .get()
            .await()
            .size()
}
