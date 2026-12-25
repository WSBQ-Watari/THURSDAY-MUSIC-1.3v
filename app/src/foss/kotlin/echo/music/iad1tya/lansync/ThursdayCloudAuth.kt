package echo.music.iad1tya.lansync

import android.content.Context

/** Stub cloud auth helper for FOSS builds without Play Services / Firebase. */
object ThursdayCloudAuth {
  const val isSupported: Boolean = false

  fun defaultDatabaseUrl(context: Context): String = ""

  fun currentUserEmail(): String? = null

  fun isSignedIn(): Boolean = false

  suspend fun signIn(email: String, password: String): String =
    throw UnsupportedOperationException("Firebase Cloud Sync requires a GMS build.")

  suspend fun signUp(email: String, password: String): String =
    throw UnsupportedOperationException("Firebase Cloud Sync requires a GMS build.")

  fun signOut() {}

  suspend fun syncPlaylists(manager: LanSyncManager, databaseUrl: String): Unit =
    throw UnsupportedOperationException("Firebase Cloud Sync requires a GMS build.")
}
