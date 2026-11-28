package com.contexivra.citizen.data

import android.content.Context
import com.contexivra.citizen.BuildConfig
import com.contexivra.citizen.model.Profile
import com.contexivra.citizen.model.profileFromMap
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

private const val EMULATOR_APP = "local-emulators"
private const val EMULATOR_PROJECT = "demo-contexivra"
private const val FIRESTORE_PORT = 8080

class ProfileNotPublishedException : Exception("The organization has not published this profile yet.")

/** Reads the public projection of published profiles. The app never writes to Firestore. */
class ProfileRepository(context: Context) {
    val usingEmulator: Boolean = BuildConfig.EMULATOR_HOST.isNotEmpty()

    private val firestore: FirebaseFirestore = if (usingEmulator) {
        // A separate "demo-" app: it cannot reach real Firebase resources.
        val app = FirebaseApp.getApps(context).firstOrNull { it.name == EMULATOR_APP }
            ?: FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setProjectId(EMULATOR_PROJECT)
                    .setApplicationId("1:1:android:demo")
                    .setApiKey("demo-api-key")
                    .build(),
                EMULATOR_APP,
            )
        FirebaseFirestore.getInstance(app).also {
            try {
                it.useEmulator(BuildConfig.EMULATOR_HOST, FIRESTORE_PORT)
            } catch (e: IllegalStateException) {
                // Already configured by an earlier instance of this repository.
            }
        }
    } else {
        FirebaseFirestore.getInstance()
    }

    suspend fun published(organizationId: String, profileId: String): Profile {
        val snapshot = firestore.collection("publishedProfiles")
            .document("${organizationId}_$profileId")
            .get()
            .await()
        val data = snapshot.data ?: throw ProfileNotPublishedException()
        return profileFromMap(data)
    }
}
