package com.osei.browser.data

import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import kotlinx.coroutines.tasks.await

private const val FIRESTORE_DATABASE_ID =
    "ai-studio-oseibrowser-69a112f1-d2c0-487f-a30b-2608236b72e6"

private val VALID_SEARCH_ENGINES = setOf("duckduckgo", "google", "brave", "bing", "startpage")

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
    private val db get() = Firebase.firestore(FIRESTORE_DATABASE_ID)

    suspend fun getProfile(uid: String): UserProfileData? {
        return try {
            val snap = db.collection("users")
                .document(uid)
                .collection("private")
                .document("profile")
                .get()
                .await()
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

    suspend fun ensureProfileExists(fallback: UserProfileData): UserProfileData {
        val uid = fallback.uid.ifBlank { auth.currentUser?.uid ?: return fallback }
        val docRef = db.collection("users").document(uid).collection("private").document("profile")
        val snap = docRef.get().await()
        if (snap.exists()) {
            val data = snap.data
            if (data != null) {
                return UserProfileData(
                    uid = data["uid"] as? String ?: uid,
                    displayName = data["displayName"] as? String ?: fallback.displayName,
                    email = data["email"] as? String ?: fallback.email,
                    photoURL = data["photoURL"] as? String ?: "",
                    bio = data["bio"] as? String ?: "",
                    preferredSearchEngine = data["preferredSearchEngine"] as? String ?: "duckduckgo",
                    syncEnabled = data["syncEnabled"] as? Boolean ?: true
                )
            }
        }
        val normalized = normalizeProfile(fallback, uid)
        if (normalized.email.isBlank()) return normalized
        docRef.set(buildCreateMap(normalized)).await()
        return normalized
    }

    suspend fun saveProfile(profile: UserProfileData) {
        val uid = profile.uid.ifBlank { auth.currentUser?.uid ?: return }
        val normalized = normalizeProfile(profile, uid)
        require(normalized.email.isNotBlank()) { "A valid account email is required to save your profile." }

        val docRef = db.collection("users").document(uid).collection("private").document("profile")
        val existing = docRef.get().await()
        if (existing.exists()) {
            val updateMap = mapOf(
                "displayName" to normalized.displayName,
                "email" to normalized.email,
                "photoURL" to normalized.photoURL,
                "bio" to normalized.bio,
                "preferredSearchEngine" to normalized.preferredSearchEngine,
                "syncEnabled" to normalized.syncEnabled,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.update(updateMap).await()
        } else {
            docRef.set(buildCreateMap(normalized)).await()
        }
    }

    private fun normalizeProfile(profile: UserProfileData, uid: String): UserProfileData {
        val resolvedEmail = profile.email.trim()
            .ifBlank { auth.currentUser?.email.orEmpty().trim() }
            .take(254)
        val safeName = profile.displayName.trim()
            .ifBlank { resolvedEmail.substringBefore('@').ifBlank { "Osei User" } }
            .take(80)
        val safeEngine = profile.preferredSearchEngine.lowercase()
            .takeIf { it in VALID_SEARCH_ENGINES }
            ?: "duckduckgo"
        return profile.copy(
            uid = uid,
            displayName = safeName,
            email = resolvedEmail,
            photoURL = profile.photoURL.trim().take(500),
            bio = profile.bio.trim().take(300),
            preferredSearchEngine = safeEngine
        )
    }

    private fun buildCreateMap(profile: UserProfileData): Map<String, Any> = mapOf(
        "uid" to profile.uid,
        "displayName" to profile.displayName,
        "email" to profile.email,
        "photoURL" to profile.photoURL,
        "bio" to profile.bio,
        "preferredSearchEngine" to profile.preferredSearchEngine,
        "syncEnabled" to profile.syncEnabled,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    suspend fun syncBookmark(uid: String, id: String, title: String, url: String, folder: String) {
        try {
            val safeId = id.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128).ifBlank { return }
            val safeUrl = url.trim().take(2048)
            if (!safeUrl.startsWith("https://") && !safeUrl.startsWith("http://")) return
            val safeTitle = title.trim().ifBlank { safeUrl }.take(160)
            val safeFolder = folder.trim().ifBlank { "General" }.take(60)

            val docRef = db.collection("users").document(uid).collection("bookmarks").document(safeId)
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "title" to safeTitle,
                        "url" to safeUrl,
                        "folder" to safeFolder,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "ownerId" to uid,
                        "title" to safeTitle,
                        "url" to safeUrl,
                        "folder" to safeFolder,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        } catch (_: Exception) {
        }
    }

    suspend fun deleteBookmark(uid: String, id: String) {
        try {
            val safeId = id.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128).ifBlank { return }
            db.collection("users").document(uid).collection("bookmarks").document(safeId).delete().await()
        } catch (_: Exception) {
        }
    }

    suspend fun syncHistoryItem(uid: String, id: String, title: String, url: String) {
        try {
            val safeId = id.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128).ifBlank { return }
            val safeUrl = url.trim().take(2048)
            if (!safeUrl.startsWith("https://") && !safeUrl.startsWith("http://")) return
            val safeTitle = title.trim().ifBlank { safeUrl }.take(200)

            val docRef = db.collection("users").document(uid).collection("history").document(safeId)
            docRef.set(
                mapOf(
                    "ownerId" to uid,
                    "title" to safeTitle,
                    "url" to safeUrl,
                    "visitedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (_: Exception) {
        }
    }

    suspend fun clearHistory(uid: String) {
        try {
            val snap = db.collection("users")
                .document(uid)
                .collection("history")
                .whereEqualTo("ownerId", uid)
                .get()
                .await()
            for (doc in snap.documents) {
                doc.reference.delete().await()
            }
        } catch (_: Exception) {
        }
    }
}
