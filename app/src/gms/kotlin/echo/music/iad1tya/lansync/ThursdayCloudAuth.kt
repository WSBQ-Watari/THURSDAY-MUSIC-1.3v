package echo.music.iad1tya.lansync

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.tasks.await

/**
 * Firebase Authentication + Realtime Database cloud playlist sync helper for GMS builds.
 * Credentials and tokens are kept transient in memory and never logged.
 */
object ThursdayCloudAuth {
  const val isSupported: Boolean = true
  private const val FALLBACK_DB_URL = "https://thursdaymusic-4145b-default-rtdb.firebaseio.com"

  fun defaultDatabaseUrl(context: Context): String {
    val configured =
      runCatching { FirebaseApp.getInstance().options.databaseUrl }.getOrNull()
        ?: runCatching { FirebaseOptions.fromResource(context)?.databaseUrl }.getOrNull()
    return configured?.takeIf { it.isNotBlank() } ?: FALLBACK_DB_URL
  }

  fun currentUserEmail(): String? = runCatching { FirebaseAuth.getInstance().currentUser?.email }.getOrNull()

  fun isSignedIn(): Boolean = runCatching { FirebaseAuth.getInstance().currentUser != null }.getOrDefault(false)

  suspend fun signIn(email: String, password: String): String {
    val auth = FirebaseAuth.getInstance()
    val res = auth.signInWithEmailAndPassword(email.trim(), password).await()
    return res.user?.email ?: email.trim()
  }

  suspend fun signUp(email: String, password: String): String {
    val auth = FirebaseAuth.getInstance()
    val res = auth.createUserWithEmailAndPassword(email.trim(), password).await()
    return res.user?.email ?: email.trim()
  }

  fun signOut() {
    runCatching { FirebaseAuth.getInstance().signOut() }
  }

  suspend fun syncPlaylists(manager: LanSyncManager, databaseUrl: String) {
    val user =
      FirebaseAuth.getInstance().currentUser
        ?: throw IllegalStateException("Please sign in with your Firebase email and password first.")
    val token =
      user.getIdToken(false).await().token?.takeIf { it.isNotBlank() }
        ?: throw IllegalStateException("Could not retrieve a Firebase ID token.")
    manager.syncFirebasePlaylists(databaseUrl, user.uid, token)
  }
}
