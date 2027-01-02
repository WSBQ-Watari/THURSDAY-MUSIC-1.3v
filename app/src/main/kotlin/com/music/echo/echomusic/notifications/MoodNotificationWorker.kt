package echo.music.iad1tya.echomusic.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import echo.music.iad1tya.MainActivity
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.AppLanguageKey
import echo.music.iad1tya.constants.EnableMoodNotificationsKey
import echo.music.iad1tya.constants.EnableWeatherMoodNotificationsKey
import echo.music.iad1tya.notifications.MoodNotificationCatalog
import echo.music.iad1tya.notifications.WeatherMood
import echo.music.iad1tya.utils.dataStore
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Delivers playful, rate-limited, time/day/weather-aware music nudges (Zomato-style):
 * Hinglish for Indian users, localized copy for supported languages, and English fallback.
 *
 * Privacy-first: never requests location permission. Weather lookup uses Open-Meteo (HTTPS,
 * keyless) only if coarse/fine location permission is already granted, rounding coordinates to
 * 2 decimal places (~1.1 km).
 */
class MoodNotificationWorker(appContext: Context, workerParams: WorkerParameters) :
  CoroutineWorker(appContext, workerParams) {

  override suspend fun doWork(): Result {
    val prefs = runCatching { applicationContext.dataStore.data.first() }.getOrNull()
    val enabled = prefs?.get(EnableMoodNotificationsKey) ?: true
    if (!enabled) return Result.success()

    if (
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(
          applicationContext,
          Manifest.permission.POST_NOTIFICATIONS,
        ) != PackageManager.PERMISSION_GRANTED
    ) {
      return Result.success()
    }

    val now = LocalDateTime.now()
    if (MoodNotificationCatalog.isQuietHour(now.hour)) return Result.success()

    val state = applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val today = LocalDate.now().toString()
    val lastDate = state.getString(KEY_LAST_DATE, "")
    val countToday = if (lastDate == today) state.getInt(KEY_COUNT_TODAY, 0) else 0
    val lastSentMs = state.getLong(KEY_LAST_SENT_MS, 0L)
    val nowMs = System.currentTimeMillis()

    if (countToday >= MAX_PER_DAY) return Result.success()
    if (lastSentMs > 0L && nowMs - lastSentMs < MIN_COOLDOWN_MS) return Result.success()

    val weatherEnabled = prefs?.get(EnableWeatherMoodNotificationsKey) ?: true
    val weather =
      if (weatherEnabled) {
        try {
          withContext(Dispatchers.IO) { fetchCoarseWeatherIfPermitted(applicationContext) }
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          Log.d(TAG, "Skipping weather mood lookup", e)
          WeatherMood.UNKNOWN
        }
      } else {
        WeatherMood.UNKNOWN
      }

    val systemLocale = Locale.getDefault()
    val moodLocale =
      MoodNotificationCatalog.resolveLocale(
        appLanguagePref = prefs?.get(AppLanguageKey),
        systemLanguage = systemLocale.language,
        systemCountry = systemLocale.country,
        timeZoneId = TimeZone.getDefault().id,
      )

    val recentList =
      state
        .getString(KEY_RECENT_IDS, "")
        .orEmpty()
        .split(',')
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    val seed = (now.dayOfYear * 31 + now.hour * 17 + countToday * 13 + (nowMs % 997).toInt())
    val message =
      MoodNotificationCatalog.selectMessage(
        locale = moodLocale,
        hourOfDay = now.hour,
        dayOfWeek = now.dayOfWeek,
        weather = weather,
        recentIds = recentList.toSet(),
        seed = seed,
      ) ?: return Result.success()

    showMoodNotification(message.title, message.body)

    val updatedRecent = (listOf(message.id) + recentList).distinct().take(MAX_RECENT_IDS)
    state.edit {
      putString(KEY_LAST_DATE, today)
      putInt(KEY_COUNT_TODAY, countToday + 1)
      putLong(KEY_LAST_SENT_MS, nowMs)
      putString(KEY_RECENT_IDS, updatedRecent.joinToString(","))
    }
    return Result.success()
  }

  private fun showMoodNotification(title: String, body: String) {
    val nm = applicationContext.getSystemService(NotificationManager::class.java)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel =
        NotificationChannel(
          CHANNEL_ID,
          "Mood & Vibe Reminders",
          NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
          description = "Occasional funny, time- and weather-aware music nudges"
        }
      nm.createNotificationChannel(channel)
    }

    val intent =
      Intent(applicationContext, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
      }
    val pending =
      PendingIntent.getActivity(
        applicationContext,
        NOTIFICATION_ID,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val notif =
      NotificationCompat.Builder(applicationContext, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_launcher_nobg)
        .setContentTitle(title)
        .setContentText(body)
        .setStyle(NotificationCompat.BigTextStyle().bigText(body))
        .setContentIntent(pending)
        .setAutoCancel(true)
        .build()

    NotificationManagerCompat.from(applicationContext).notify(NOTIFICATION_ID, notif)
  }

  @SuppressLint("MissingPermission")
  private fun fetchCoarseWeatherIfPermitted(context: Context): WeatherMood {
    val hasCoarse =
      ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    val hasFine =
      ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    if (!hasCoarse && !hasFine) return WeatherMood.UNKNOWN

    val lm = context.getSystemService(LocationManager::class.java) ?: return WeatherMood.UNKNOWN
    val loc =
      runCatching { lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) }.getOrNull()
        ?: runCatching { lm.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER) }.getOrNull()
        ?: return WeatherMood.UNKNOWN

    // Round to 2 decimal places (~1.1 km) to protect exact user location.
    val lat = String.format(Locale.US, "%.2f", loc.latitude)
    val lon = String.format(Locale.US, "%.2f", loc.longitude)
    val endpoint =
      "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=weather_code,temperature_2m"

    val conn =
      (URL(endpoint).openConnection() as? HttpURLConnection)?.apply {
        requestMethod = "GET"
        connectTimeout = 8_000
        readTimeout = 8_000
        setRequestProperty("Accept", "application/json")
      } ?: return WeatherMood.UNKNOWN

    return try {
      if (conn.responseCode !in 200..299) return WeatherMood.UNKNOWN
      val body = conn.inputStream.bufferedReader().use { it.readText() }
      val current = JSONObject(body).optJSONObject("current") ?: return WeatherMood.UNKNOWN
      val code = if (current.has("weather_code")) current.optInt("weather_code") else null
      val temp = if (current.has("temperature_2m")) current.optDouble("temperature_2m") else null
      MoodNotificationCatalog.mapOpenMeteoCode(code, temp?.takeUnless { it.isNaN() })
    } finally {
      conn.disconnect()
    }
  }

  companion object {
    private const val TAG = "MoodNotificationWorker"
    private const val WORK_NAME = "ThursdayMoodNotificationWorker"
    private const val PREFS_NAME = "mood_notifications"
    private const val CHANNEL_ID = "mood_vibes"
    private const val NOTIFICATION_ID = 1042

    private const val KEY_LAST_DATE = "last_date"
    private const val KEY_COUNT_TODAY = "count_today"
    private const val KEY_LAST_SENT_MS = "last_sent_ms"
    private const val KEY_RECENT_IDS = "recent_ids"

    private const val MAX_PER_DAY = 2
    private const val MIN_COOLDOWN_MS = 6L * 60L * 60L * 1000L
    private const val MAX_RECENT_IDS = 6

    fun schedule(context: Context) {
      try {
        val request =
          PeriodicWorkRequestBuilder<MoodNotificationWorker>(4, TimeUnit.HOURS, 45, TimeUnit.MINUTES)
            .setInitialDelay(2, TimeUnit.HOURS)
            .build()
        WorkManager.getInstance(context)
          .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
      } catch (e: Exception) {
        Log.w(TAG, "Failed to schedule MoodNotificationWorker", e)
      }
    }
  }
}
