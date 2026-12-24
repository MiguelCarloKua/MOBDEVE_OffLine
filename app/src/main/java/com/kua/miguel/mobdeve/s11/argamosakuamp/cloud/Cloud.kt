package com.kua.miguel.mobdeve.s11.argamosakuamp.cloud

import kotlinx.coroutines.flow.StateFlow
import java.io.File

data class CloudDoc(val id: String, val data: Map<String, Any?>, val syncedAt: Long)

/** OFFLINE: try again later. DENIED: the server refused this. FAILED: anything else. */
class CloudProblem(val kind: Kind) : Exception(kind.name) {
    enum class Kind { OFFLINE, DENIED, FAILED }
}

/** The account's copy of the data. The app only talks to this, so tests can stand in for the server. */
interface Cloud {
    /** Documents changed after [after], oldest change first. Deleted ones come as {deleted: true}. */
    suspend fun changed(uid: String, table: String, after: Long): List<CloudDoc>
    /** Saves all of [docs] or none of them. */
    suspend fun push(uid: String, table: String, docs: Map<String, Map<String, Any?>>)
    suspend fun profile(uid: String): Map<String, Any?>?
    suspend fun saveProfile(uid: String, fields: Map<String, Any?>)
    /** What the first version of the app saved. Read once, never changed. */
    suspend fun oldDocs(uid: String, collection: String): List<CloudDoc>
    suspend fun uploadPhoto(uid: String, name: String, file: File)
    suspend fun downloadPhoto(uid: String, name: String, to: File)
    suspend fun deletePhoto(uid: String, name: String)
    /** Everything this person has in the account, the old collections and photos included. */
    suspend fun deleteEverything(uid: String)
}

data class User(val uid: String, val email: String)

/** Why signing in or changing the account did not work. None of them says whether an account exists. */
class AuthProblem(val kind: Kind) : Exception(kind.name) {
    enum class Kind { OFFLINE, TOO_MANY, NO_MATCH, CANNOT_CREATE, WEAK_PASSWORD, BAD_EMAIL, LOG_IN_AGAIN, FAILED }
}

interface Auth {
    val user: StateFlow<User?>
    suspend fun signIn(email: String, password: String)
    suspend fun signUp(email: String, password: String)
    /** Never tells whether the address has an account. */
    suspend fun sendReset(email: String)
    suspend fun confirmPassword(password: String)
    /** Sends a link to [email]. The address changes once the link is opened. */
    suspend fun changeEmail(email: String)
    suspend fun changePassword(password: String)
    suspend fun deleteAccount()
    fun signOut()
}
