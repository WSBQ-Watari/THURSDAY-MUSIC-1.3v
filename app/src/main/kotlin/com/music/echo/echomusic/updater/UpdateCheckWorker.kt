package echo.music.iad1tya.echomusic.updater

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import echo.music.iad1tya.echomusic.UpdateNotificationHelper
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

/**
 * Periodically checks for new Thursday Music releases in the background so users on 1.3.4+
 * receive update notifications even without opening the app.
 */
class UpdateCheckWorker(appContext: Context, workerParams: WorkerParameters) :
  CoroutineWorker(appContext, workerParams) {

  override suspend fun doWork(): Result {
    if (
      !getAutoUpdateCheckSetting(applicationContext) ||
        !getUpdateNotificationsSetting(applicationContext)
    ) {
      return Result.success()
    }

    return try {
      checkForUpdate(
        context = applicationContext,
        onSuccess = { latestVersion, isAvailable, _, _, _, _, _, apkUrl ->
          saveUpdateAvailableState(applicationContext, isAvailable)
          if (isAvailable && getLastNotifiedVersion(applicationContext) != latestVersion) {
            val targetUrl =
              apkUrl?.takeIf { it.startsWith("https://") } ?: "https://thursdaymusic.vercel.app"
            if (
              UpdateNotificationHelper.showUpdateNotification(
                applicationContext,
                latestVersion,
                targetUrl,
              )
            ) {
              saveLastNotifiedVersion(applicationContext, latestVersion)
            }
          }
        },
        onError = { Log.d(TAG, "Background update check failed") },
      )
      Result.success()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "Background update check error", e)
      Result.success()
    }
  }

  companion object {
    private const val TAG = "UpdateCheckWorker"
    private const val WORK_NAME = "ThursdayUpdateCheckWorker"

    fun schedule(context: Context) {
      try {
        val request =
          PeriodicWorkRequestBuilder<UpdateCheckWorker>(12, TimeUnit.HOURS, 2, TimeUnit.HOURS)
            .setInitialDelay(15, TimeUnit.MINUTES)
            .setConstraints(
              Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build(),
            )
            .build()
        WorkManager.getInstance(context)
          .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
      } catch (e: Exception) {
        Log.w(TAG, "Failed to schedule UpdateCheckWorker", e)
      }
    }
  }
}
