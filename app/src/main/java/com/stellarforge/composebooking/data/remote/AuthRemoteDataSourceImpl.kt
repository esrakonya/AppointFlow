package com.stellarforge.composebooking.data.remote

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import com.stellarforge.composebooking.data.model.AuthUser
import com.stellarforge.composebooking.utils.FirebaseConstants
import com.stellarforge.composebooking.utils.Result
import kotlinx.coroutines.tasks.await
import timber.log.Timber
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

/**
 * Concrete implementation of [AuthRemoteDataSource] using Firebase SDKs.
 *
 * **Key Architectural Pattern: Hybrid Authentication**
 *
 * Firebase Authentication handles the secure credential management (Email/Password),
 * but it doesn't natively store custom application data like "User Role" (Owner vs Customer)
 * in a way that is easily queryable or editable.
 *
 * Therefore, this class orchestrates a synchronized flow:
 * 1. **Identity:** Managed by [FirebaseAuth] (UID, Email).
 * 2. **Role & Profile:** Stored in [FirebaseFirestore] under the 'users' collection.
 *
 * Every time a user logs in or is checked, we fetch their ID from Auth and their Role from Firestore.
 */
class AuthRemoteDataSourceImpl @Inject constructor(
    private val firebaseAuth: FirebaseAuth,
    private val firestore: FirebaseFirestore
) : AuthRemoteDataSource {

    override suspend fun getCurrentUser(): Result<AuthUser?> {
        return try {
            val firebaseUser: FirebaseUser? = firebaseAuth.currentUser
            // If user is logged in, verify role from Firestore
            val authUser: AuthUser? = firebaseUser?.let { convertFirebaseUserToAuthUser(it) }
            Result.Success(authUser)
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun signInWithEmailPassword(
        email: String,
        password: String,
        roleIfMissing: String
    ): Result<AuthUser> {
        return try {
            val authResult = firebaseAuth.signInWithEmailAndPassword(email, password).await()
            val firebaseUser = authResult.user
            if (firebaseUser != null) {
                // Fetch the role immediately after sign in
                Result.Success(convertFirebaseUserToAuthUser(firebaseUser, roleIfMissing))
            } else {
                Result.Error(Exception("Firebase Authentication returned null user after successful sign in."))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun signUpWithEmailPassword(
        email: String,
        password: String,
        role: String
    ): Result<AuthUser> {
        return try {
            // 1. Create User in Firebase Auth
            val authResult = firebaseAuth.createUserWithEmailAndPassword(email, password).await()
            val firebaseUser = authResult.user

            if (firebaseUser != null) {
                // 2. Create User Document in Firestore with the Role
                val newUserForFirestore = hashMapOf(
                    "email" to firebaseUser.email,
                    "role" to role
                )
                try {
                    firestore.collection(FirebaseConstants.USERS_COLLECTION)
                        .document(firebaseUser.uid)
                        .set(newUserForFirestore)
                        .await()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Without its profile the account has no role. Remove it so the
                    // user can sign up again with the same email.
                    deleteOrphanedAuthUser(firebaseUser)
                    throw e
                }

                // 3. Return Combined Result
                val authUser = AuthUser(
                    uid = firebaseUser.uid,
                    email = firebaseUser.email,
                    isAnonymous = firebaseUser.isAnonymous,
                    role = role
                )
                Result.Success(authUser)
            } else {
                Result.Error(Exception("Firebase Authentication returned null user after successful sign up."))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun signOut(): Result<Unit> {
        return try {
            firebaseAuth.signOut()
            Result.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    /**
     * Bridges the gap between [FirebaseUser] and our domain [AuthUser].
     * Performs a network call to Firestore to fetch the user's role.
     */
    /**
     * Compensating action for a sign up that created the Auth account but not its profile.
     * If this also fails, the next sign in repairs the profile (see [convertFirebaseUserToAuthUser]).
     */
    private suspend fun deleteOrphanedAuthUser(firebaseUser: FirebaseUser) {
        try {
            firebaseUser.delete().await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Could not roll back the Auth account after a failed sign up.")
        }
    }

    /**
     * Reads the user's role from Firestore.
     *
     * If the profile document is missing (a sign up that was interrupted after the Auth account
     * was created) and [roleIfMissing] is given, the profile is created with that role. The role
     * comes from the login screen the user chose, so an owner is not silently turned into a customer.
     */
    private suspend fun convertFirebaseUserToAuthUser(
        firebaseUser: FirebaseUser,
        roleIfMissing: String? = null
    ): AuthUser {
        val userRef = firestore.collection(FirebaseConstants.USERS_COLLECTION)
            .document(firebaseUser.uid)
        val userDocument = userRef.get().await()

        val role = when {
            userDocument.exists() -> userDocument.getString("role") ?: "customer"
            roleIfMissing != null -> {
                Timber.w("Profile missing for ${firebaseUser.uid}; repairing it with role '$roleIfMissing'.")
                userRef.set(hashMapOf("email" to firebaseUser.email, "role" to roleIfMissing)).await()
                roleIfMissing
            }
            // Session check without a login screen: keep the previous fallback
            else -> "customer"
        }

        return AuthUser(
            uid = firebaseUser.uid,
            email = firebaseUser.email,
            isAnonymous = firebaseUser.isAnonymous,
            role = role
        )
    }
}