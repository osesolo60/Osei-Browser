package com.osei.browser.data

import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import kotlinx.coroutines.tasks.await

data class UserProfileData(
    val uid: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoURL: String = "",
    val bio: String = "",
    val preferredSearchEngine: String = "duckduckgo",
    val syncEnabled: Boolean = true
)

class FirestoreSyncRepository {
    private val auth get() = Firebase.auth
    private val db get() = Firebase.firestore

    suspend fun getProfile(uid: String): UserProfileData? {
        return try {
            val snap = db.collection("users").document(uid).collection("private").document("profile").get().await()
            if (!snap.exists()) return null
            val data = snap.data ?: return null
            UserProfileData(
                uid = data["uid"] as? String ?: uid,
                displayName = data["displayName"] as? String ?: "",
                email = data["email"] as? String ?: "",
                photoURL = data["photoURL"] as? String ?: "",
                bio = data["bio"] as? String ?: "",
                preferredSearchEngine = data["preferredSearchEngine"] as? String ?: "duckduckgo",
                syncEnabled = data["syncEnabled"] as? Boolean ?: true
            )
        } catch (_: Exception) {
            null
        }
    }

    suspend fun saveProfile(profile: UserProfileData) {
        val uid = profile.uid.ifBlank { auth.currentUser?.uid ?: return }
        val docRef = db.collection("users").document(uid).collection("private").document("profile")
        val map = mapOf(
            "uid" to uid,
            "displayName" to profile.displayName,
            "email" to profile.email,
            "photoURL" to profile.photoURL,
            "bio" to profile.bio,
            "preferredSearchEngine" to profile.preferredSearchEngine,
            "syncEnabled" to profile.syncEnabled,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        docRef.set(map).await()
    }

    suspend fun syncBookmark(uid: String, id: String, title: String, url: String, folder: String) {
        try {
            val docRef = db.collection("users").document(uid).collection("bookmarks").document(id)
            val map = mapOf(
                "ownerId" to uid,
                "title" to title,
                "url" to url,
                "folder" to folder,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(map).await()
        } catch (_: Exception) {}
    }

    suspend fun deleteBookmark(uid: String, id: String) {
        try {
            db.collection("users").document(uid).collection("bookmarks").document(id).delete().await()
        } catch (_: Exception) {}
    }

    suspend fun syncHistoryItem(uid: String, id: String, title: String, url: String) {
        try {
            val docRef = db.collection("users").document(uid).collection("history").document(id)
            val map = mapOf(
                "ownerId" to uid,
                "title" to title,
                "url" to url,
                "visitedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(map).await()
        } catch (_: Exception) {}
    }

    suspend fun clearHistory(uid: String) {
        try {
            val snap = db.collection("users").document(uid).collection("history").whereEqualTo("ownerId", uid).get().await()
            for (doc in snap.documents) {
                doc.reference.delete().await()
            }
        } catch (_: Exception) {}
    }
}
