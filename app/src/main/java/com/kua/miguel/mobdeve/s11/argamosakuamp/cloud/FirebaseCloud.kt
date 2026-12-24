package com.kua.miguel.mobdeve.s11.argamosakuamp.cloud

import android.net.Uri
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.Timestamp
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreException.Code
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.memoryCacheSettings
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.Date

private const val WAIT = 30_000L
private const val PAGE = 300L

/** Firestore and Storage. Room is the phone's copy, so Firestore keeps none of its own on disk. */
class FirebaseCloud(private val db: FirebaseFirestore, private val storage: FirebaseStorage) : Cloud {
    init {
        db.firestoreSettings = firestoreSettings { setLocalCacheSettings(memoryCacheSettings {}) }
        storage.maxUploadRetryTimeMillis = WAIT
        storage.maxDownloadRetryTimeMillis = WAIT
        storage.maxOperationRetryTimeMillis = WAIT
    }

    private fun user(uid: String) = db.collection("users").document(uid)
    private fun photo(uid: String, name: String) = storage.reference.child("images").child(uid).child(name)

    override suspend fun changed(uid: String, table: String, after: Long): List<CloudDoc> = guard {
        val out = ArrayList<CloudDoc>()
        var last: DocumentSnapshot? = null
        do {
            var q: Query = user(uid).collection(table).whereGreaterThan("syncedAt", Timestamp(Date(after))).orderBy("syncedAt").limit(PAGE)
            last?.let { q = q.startAfter(it) }
            val page = withTimeout(WAIT) { q.get(Source.SERVER).await() }.documents
            page.mapTo(out) { CloudDoc(it.id, it.data.orEmpty(), it.getTimestamp("syncedAt")?.toDate()?.time ?: 0) }
            last = page.lastOrNull()
        } while (page.size >= PAGE)
        out
    }

    override suspend fun push(uid: String, table: String, docs: Map<String, Map<String, Any?>>) = guard {
        val batch = db.batch()
        for ((id, data) in docs) batch.set(user(uid).collection(table).document(id), data + ("syncedAt" to FieldValue.serverTimestamp()))
        withTimeout(WAIT) { batch.commit().await() }
        Unit
    }

    override suspend fun profile(uid: String): Map<String, Any?>? = guard { withTimeout(WAIT) { user(uid).get(Source.SERVER).await() }.data }

    override suspend fun saveProfile(uid: String, fields: Map<String, Any?>) = guard {
        withTimeout(WAIT) { user(uid).set(fields, SetOptions.merge()).await() }
        Unit
    }

    override suspend fun oldDocs(uid: String, collection: String): List<CloudDoc> = guard {
        withTimeout(WAIT) { user(uid).collection(collection).get(Source.SERVER).await() }.documents.map { CloudDoc(it.id, it.data.orEmpty(), 0) }
    }

    override suspend fun uploadPhoto(uid: String, name: String, file: File) = guard {
        val type = com.google.firebase.storage.StorageMetadata.Builder().setContentType("image/jpeg").build()
        photo(uid, name).putFile(Uri.fromFile(file), type).await()
        Unit
    }

    override suspend fun downloadPhoto(uid: String, name: String, to: File) = guard {
        photo(uid, name).getFile(to).await()
        Unit
    }

    override suspend fun deletePhoto(uid: String, name: String) = guard { dropPhoto(uid, name) }

    private suspend fun dropPhoto(uid: String, name: String) {
        try {
            photo(uid, name).delete().await()
        } catch (e: StorageException) {
            if (e.errorCode != StorageException.ERROR_OBJECT_NOT_FOUND) throw e
        }
    }

    override suspend fun deleteEverything(uid: String) = guard {
        for (p in storage.reference.child("images").child(uid).listAll().await().items) dropPhoto(uid, p.name)
        for (name in listOf("items", "lists", "trips", "pantry", "recipes", "aisles", "currentList", "pastLists")) {
            while (true) {
                val page = withTimeout(WAIT) { user(uid).collection(name).limit(PAGE).get(Source.SERVER).await() }.documents
                if (page.isEmpty()) break
                val batch = db.batch()
                page.forEach { batch.delete(it.reference) }
                withTimeout(WAIT) { batch.commit().await() }
            }
        }
        withTimeout(WAIT) { user(uid).delete().await() }
        Unit
    }

    private inline fun <T> guard(block: () -> T): T = try {
        block()
    } catch (e: TimeoutCancellationException) {
        throw CloudProblem(CloudProblem.Kind.OFFLINE)
    } catch (e: FirebaseFirestoreException) {
        throw CloudProblem(
            when (e.code) {
                Code.UNAVAILABLE, Code.DEADLINE_EXCEEDED -> CloudProblem.Kind.OFFLINE
                Code.PERMISSION_DENIED, Code.INVALID_ARGUMENT, Code.UNAUTHENTICATED -> CloudProblem.Kind.DENIED
                else -> CloudProblem.Kind.FAILED
            },
        )
    } catch (e: StorageException) {
        throw CloudProblem(
            when (e.errorCode) {
                StorageException.ERROR_RETRY_LIMIT_EXCEEDED -> CloudProblem.Kind.OFFLINE
                StorageException.ERROR_NOT_AUTHORIZED, StorageException.ERROR_NOT_AUTHENTICATED -> CloudProblem.Kind.DENIED
                else -> CloudProblem.Kind.FAILED
            },
        )
    } catch (e: FirebaseNetworkException) {
        throw CloudProblem(CloudProblem.Kind.OFFLINE)
    }
}

class FirebaseAccounts(private val auth: FirebaseAuth) : Auth {
    private val current = MutableStateFlow(read())
    override val user: StateFlow<User?> = current

    init {
        auth.addAuthStateListener { current.value = read() }
    }

    private fun read() = auth.currentUser?.let { User(it.uid, it.email.orEmpty()) }

    override suspend fun signIn(email: String, password: String) = guard { auth.signInWithEmailAndPassword(email, password).await(); Unit }
    override suspend fun signUp(email: String, password: String) = guard { auth.createUserWithEmailAndPassword(email, password).await(); Unit }

    override suspend fun sendReset(email: String) = guard {
        try {
            auth.sendPasswordResetEmail(email).await()
        } catch (e: FirebaseAuthInvalidUserException) {
            // No such account. The screen says the same either way.
        }
        Unit
    }

    override suspend fun confirmPassword(password: String) = guard {
        val me = auth.currentUser ?: throw AuthProblem(AuthProblem.Kind.LOG_IN_AGAIN)
        me.reauthenticate(EmailAuthProvider.getCredential(me.email.orEmpty(), password)).await()
        Unit
    }

    override suspend fun changeEmail(email: String) = guard {
        try {
            auth.currentUser!!.verifyBeforeUpdateEmail(email).await()
        } catch (e: FirebaseAuthUserCollisionException) {
            // The address is taken. Saying so would tell a stranger that it has an account.
        }
        Unit
    }

    override suspend fun changePassword(password: String) = guard { auth.currentUser!!.updatePassword(password).await(); Unit }
    override suspend fun deleteAccount() = guard { auth.currentUser!!.delete().await(); Unit }
    override fun signOut() = auth.signOut()

    private inline fun <T> guard(block: () -> T): T = try {
        block()
    } catch (e: FirebaseNetworkException) {
        throw AuthProblem(AuthProblem.Kind.OFFLINE)
    } catch (e: FirebaseTooManyRequestsException) {
        throw AuthProblem(AuthProblem.Kind.TOO_MANY)
    } catch (e: FirebaseAuthWeakPasswordException) {
        throw AuthProblem(AuthProblem.Kind.WEAK_PASSWORD)
    } catch (e: FirebaseAuthRecentLoginRequiredException) {
        throw AuthProblem(AuthProblem.Kind.LOG_IN_AGAIN)
    } catch (e: FirebaseAuthUserCollisionException) {
        throw AuthProblem(AuthProblem.Kind.CANNOT_CREATE)
    } catch (e: FirebaseAuthInvalidUserException) {
        throw AuthProblem(AuthProblem.Kind.NO_MATCH)
    } catch (e: FirebaseAuthInvalidCredentialsException) {
        throw AuthProblem(if (e.errorCode == "ERROR_INVALID_EMAIL") AuthProblem.Kind.BAD_EMAIL else AuthProblem.Kind.NO_MATCH)
    } catch (e: com.google.firebase.FirebaseException) {
        throw AuthProblem(AuthProblem.Kind.FAILED)
    }
}
