package com.stellarforge.composebooking.data.remote

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.stellarforge.composebooking.utils.FirebaseConstants
import com.stellarforge.composebooking.utils.Result
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/**
 * Integration tests for sign up / sign in consistency in [AuthRemoteDataSourceImpl].
 *
 * Runs against the local Firebase emulators (Auth + Firestore). Covers the case where the
 * Auth account is created but its 'users' profile (which holds the role) is not.
 *
 * Run with the emulators started from the project root:
 * firebase emulators:exec --only auth,firestore --project demo-appointflow "./gradlew connectedDebugAndroidTest"
 */
@RunWith(AndroidJUnit4::class)
class AuthProfileEmulatorTest {

    private companion object {
        const val EMULATOR_HOST = "10.0.2.2"
        const val AUTH_PORT = 9099
        const val FIRESTORE_PORT = 8085
        const val PROJECT_ID = "demo-appointflow"
        const val PASSWORD = "password123"
    }

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val apps = mutableListOf<FirebaseApp>()

    @After
    fun tearDown() {
        apps.forEach { it.delete() }
    }

    private fun newApp(): Pair<FirebaseAuth, FirebaseFirestore> {
        val options = FirebaseOptions.Builder()
            .setProjectId(PROJECT_ID)
            .setApplicationId("1:000000000000:android:0000000000000000")
            .setApiKey("fake-api-key-for-emulator")
            .build()
        val app = FirebaseApp.initializeApp(context, options, "auth-${UUID.randomUUID()}")
        apps += app
        val auth = FirebaseAuth.getInstance(app).apply { useEmulator(EMULATOR_HOST, AUTH_PORT) }
        val firestore = FirebaseFirestore.getInstance(app).apply { useEmulator(EMULATOR_HOST, FIRESTORE_PORT) }
        return auth to firestore
    }

    private fun newEmail() = "user-${UUID.randomUUID()}@example.com"

    @Test
    fun signUp_whenProfileCannotBeWritten_removesTheAuthAccount() = runBlocking {
        val (auth, _) = newApp()
        // Firestore of a second app where nobody is signed in: the security rules
        // reject the profile write with PERMISSION_DENIED, like a real failed write.
        val (_, signedOutFirestore) = newApp()
        val dataSource = AuthRemoteDataSourceImpl(auth, signedOutFirestore)
        val email = newEmail()

        val result = dataSource.signUpWithEmailPassword(email, PASSWORD, "owner")

        assertTrue("expected error, got $result", result is Result.Error)
        // The rollback deleted the account, so the same email can be used again
        val retry = auth.createUserWithEmailAndPassword(email, PASSWORD).await()
        assertNotNull(retry.user)
    }

    @Test
    fun signIn_withMissingProfile_repairsItWithTheRoleOfTheLoginScreen() = runBlocking {
        val (auth, firestore) = newApp()
        val email = newEmail()
        // An Auth account without a 'users' profile, as after an interrupted sign up
        val uid = auth.createUserWithEmailAndPassword(email, PASSWORD).await().user!!.uid
        auth.signOut()
        val dataSource = AuthRemoteDataSourceImpl(auth, firestore)

        val result = dataSource.signInWithEmailPassword(email, PASSWORD, roleIfMissing = "owner")

        assertTrue("expected success, got $result", result is Result.Success)
        assertEquals("owner", (result as Result.Success).data.role)
        val profile = firestore.collection(FirebaseConstants.USERS_COLLECTION).document(uid).get().await()
        assertEquals("owner", profile.getString("role"))
    }

    @Test
    fun signIn_withExistingProfile_keepsItsRole() = runBlocking {
        val (auth, firestore) = newApp()
        val email = newEmail()
        val dataSource = AuthRemoteDataSourceImpl(auth, firestore)
        assertTrue(dataSource.signUpWithEmailPassword(email, PASSWORD, "customer") is Result.Success)
        auth.signOut()

        // Signing in through the owner screen must not turn a customer into an owner
        val result = dataSource.signInWithEmailPassword(email, PASSWORD, roleIfMissing = "owner")

        assertTrue("expected success, got $result", result is Result.Success)
        assertEquals("customer", (result as Result.Success).data.role)
    }
}
