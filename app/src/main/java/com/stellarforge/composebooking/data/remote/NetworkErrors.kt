package com.stellarforge.composebooking.data.remote

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.firestore.FirebaseFirestoreException
import com.stellarforge.composebooking.domain.NetworkUnavailableException

/**
 * Returns a [NetworkUnavailableException] if this exception (or one of its causes)
 * means the server could not be reached, otherwise the exception itself.
 */
internal fun Exception.mapNetworkError(): Exception {
    val isNetworkError = generateSequence<Throwable>(this) { it.cause }.any {
        it is FirebaseNetworkException ||
            (it is FirebaseFirestoreException && it.code == FirebaseFirestoreException.Code.UNAVAILABLE)
    }
    return if (isNetworkError) NetworkUnavailableException(this) else this
}
