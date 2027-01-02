package echo.music.iad1tya.notifications

import java.time.DayOfWeek
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoodNotificationCatalogTest {

  @Test
  fun indiaUsersGetHinglishEvenWithEnglishSystemLanguage() {
    assertEquals(
      MoodLocale.HINGLISH,
      MoodNotificationCatalog.resolveLocale(
        appLanguagePref = "SYSTEM_DEFAULT",
        systemLanguage = "en",
        systemCountry = "IN",
        timeZoneId = "Asia/Kolkata",
      ),
    )
    assertEquals(
      MoodLocale.HINGLISH,
      MoodNotificationCatalog.resolveLocale(
        appLanguagePref = "en",
        systemLanguage = "en",
        systemCountry = "US",
        timeZoneId = "Asia/Calcutta",
      ),
    )
  }

  @Test
  fun nonIndiaUsersGetOwnLanguageOrEnglishFallback() {
    assertEquals(
      MoodLocale.SPANISH,
      MoodNotificationCatalog.resolveLocale("SYSTEM_DEFAULT", "es", "MX", "America/Mexico_City"),
    )
    assertEquals(
      MoodLocale.FRENCH,
      MoodNotificationCatalog.resolveLocale("fr", "en", "IN", "Asia/Kolkata"),
    )
    assertEquals(
      MoodLocale.INDONESIAN,
      MoodNotificationCatalog.resolveLocale("SYSTEM_DEFAULT", "in", "ID", "Asia/Jakarta"),
    )
    assertEquals(
      MoodLocale.ENGLISH,
      MoodNotificationCatalog.resolveLocale("SYSTEM_DEFAULT", "en", "US", "America/New_York"),
    )
    assertEquals(
      MoodLocale.ENGLISH,
      MoodNotificationCatalog.resolveLocale("SYSTEM_DEFAULT", "sv", "SE", "Europe/Stockholm"),
    )
  }

  @Test
  fun mapsOpenMeteoWeatherCodesAndTemperatures() {
    assertEquals(WeatherMood.THUNDERSTORM, MoodNotificationCatalog.mapOpenMeteoCode(95, 28.0))
    assertEquals(WeatherMood.RAIN, MoodNotificationCatalog.mapOpenMeteoCode(61, 24.0))
    assertEquals(WeatherMood.HEATWAVE, MoodNotificationCatalog.mapOpenMeteoCode(0, 39.5))
    assertEquals(WeatherMood.COLD, MoodNotificationCatalog.mapOpenMeteoCode(3, 10.0))
    assertEquals(WeatherMood.CLOUDY, MoodNotificationCatalog.mapOpenMeteoCode(3, 22.0))
    assertEquals(WeatherMood.CLEAR, MoodNotificationCatalog.mapOpenMeteoCode(0, 23.0))
    assertEquals(WeatherMood.UNKNOWN, MoodNotificationCatalog.mapOpenMeteoCode(null, null))
  }

  @Test
  fun suppressesMessagesDuringQuietHoursAndAvoidsImmediateRepeats() {
    assertNull(
      MoodNotificationCatalog.selectMessage(
        locale = MoodLocale.HINGLISH,
        hourOfDay = 3,
        dayOfWeek = DayOfWeek.TUESDAY,
      ),
    )

    val first =
      MoodNotificationCatalog.selectMessage(
        locale = MoodLocale.HINGLISH,
        hourOfDay = 18,
        dayOfWeek = DayOfWeek.TUESDAY,
        weather = WeatherMood.RAIN,
        seed = 1,
      )
    val second =
      MoodNotificationCatalog.selectMessage(
        locale = MoodLocale.HINGLISH,
        hourOfDay = 18,
        dayOfWeek = DayOfWeek.TUESDAY,
        weather = WeatherMood.RAIN,
        recentIds = setOfNotNull(first?.id),
        seed = 1,
      )
    assertNotNull(first)
    assertNotNull(second)
    assertNotEquals(first?.id, second?.id)
  }

  @Test
  fun everySupportedLocaleReturnsNonBlankMessagesAcrossSlots() {
    for (locale in MoodLocale.entries) {
      for (hour in listOf(9, 14, 18, 22)) {
        val msg =
          MoodNotificationCatalog.selectMessage(
            locale = locale,
            hourOfDay = hour,
            dayOfWeek = DayOfWeek.THURSDAY,
            weather = WeatherMood.RAIN,
            seed = hour,
          )
        assertNotNull("Expected message for $locale at $hour", msg)
        assertTrue(msg!!.title.isNotBlank())
        assertTrue(msg.body.isNotBlank())
      }
    }
  }
}
