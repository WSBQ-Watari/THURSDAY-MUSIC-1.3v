package echo.music.iad1tya.notifications

import java.time.DayOfWeek
import java.util.Locale
import kotlin.math.abs

enum class MoodLocale {
  HINGLISH,
  ENGLISH,
  SPANISH,
  PORTUGUESE,
  FRENCH,
  GERMAN,
  INDONESIAN,
  JAPANESE,
}

enum class WeatherMood {
  RAIN,
  THUNDERSTORM,
  HEATWAVE,
  COLD,
  CLOUDY,
  CLEAR,
  UNKNOWN,
}

enum class TimeSlot {
  QUIET,
  MORNING,
  AFTERNOON,
  EVENING,
  NIGHT,
}

data class MoodNotificationMessage(
  val id: String,
  val title: String,
  val body: String,
)

/**
 * Pure-Kotlin catalog and selector for playful, time/day/weather-aware music nudges.
 *
 * Indian users receive Hinglish copy (even when Android's system language is English), users of
 * other supported languages receive localized copy, and everyone else defaults to English.
 */
object MoodNotificationCatalog {

  private val INDIA_TIMEZONES = setOf("Asia/Kolkata", "Asia/Calcutta")

  fun resolveLocale(
    appLanguagePref: String?,
    systemLanguage: String,
    systemCountry: String,
    timeZoneId: String,
  ): MoodLocale {
    val isIndia =
      systemCountry.equals("IN", ignoreCase = true) ||
        timeZoneId in INDIA_TIMEZONES ||
        systemLanguage.equals("hi", ignoreCase = true)

    val prefTag = appLanguagePref?.trim().orEmpty()
    val hasExplicitAppLanguage =
      prefTag.isNotEmpty() && !prefTag.equals("SYSTEM_DEFAULT", ignoreCase = true)

    if (hasExplicitAppLanguage) {
      val lang = prefTag.substringBefore('-').substringBefore('_').lowercase(Locale.ROOT)
      return when (lang) {
        "hi" -> MoodLocale.HINGLISH
        "es" -> MoodLocale.SPANISH
        "pt" -> MoodLocale.PORTUGUESE
        "fr" -> MoodLocale.FRENCH
        "de" -> MoodLocale.GERMAN
        "id", "in" -> MoodLocale.INDONESIAN
        "ja" -> MoodLocale.JAPANESE
        "en" -> if (isIndia) MoodLocale.HINGLISH else MoodLocale.ENGLISH
        else -> if (isIndia) MoodLocale.HINGLISH else MoodLocale.ENGLISH
      }
    }

    if (isIndia) return MoodLocale.HINGLISH

    return when (systemLanguage.lowercase(Locale.ROOT)) {
      "es" -> MoodLocale.SPANISH
      "pt" -> MoodLocale.PORTUGUESE
      "fr" -> MoodLocale.FRENCH
      "de" -> MoodLocale.GERMAN
      "id", "in" -> MoodLocale.INDONESIAN
      "ja" -> MoodLocale.JAPANESE
      else -> MoodLocale.ENGLISH
    }
  }

  /** Maps Open-Meteo WMO weather codes and temperature (°C) into a coarse vibe bucket. */
  fun mapOpenMeteoCode(weatherCode: Int?, tempC: Double?): WeatherMood {
    if (weatherCode != null) {
      when (weatherCode) {
        95, 96, 99 -> return WeatherMood.THUNDERSTORM
        51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> return WeatherMood.RAIN
      }
    }
    if (tempC != null) {
      if (tempC >= 35.0) return WeatherMood.HEATWAVE
      if (tempC <= 14.0) return WeatherMood.COLD
    }
    if (weatherCode != null) {
      when (weatherCode) {
        1, 2, 3, 45, 48 -> return WeatherMood.CLOUDY
        0 -> return WeatherMood.CLEAR
      }
    }
    return WeatherMood.UNKNOWN
  }

  fun isQuietHour(hourOfDay: Int): Boolean = hourOfDay in 0..7

  fun resolveTimeSlot(hourOfDay: Int): TimeSlot =
    when (hourOfDay) {
      in 0..7 -> TimeSlot.QUIET
      in 8..11 -> TimeSlot.MORNING
      in 12..16 -> TimeSlot.AFTERNOON
      in 17..20 -> TimeSlot.EVENING
      else -> TimeSlot.NIGHT
    }

  fun selectMessage(
    locale: MoodLocale,
    hourOfDay: Int,
    dayOfWeek: DayOfWeek,
    weather: WeatherMood = WeatherMood.UNKNOWN,
    recentIds: Set<String> = emptySet(),
    seed: Int = 0,
  ): MoodNotificationMessage? {
    val slot = resolveTimeSlot(hourOfDay)
    if (slot == TimeSlot.QUIET) return null

    val pool = poolFor(locale)
    val roll = abs(seed) % 100

    val weatherPool =
      when (weather) {
        WeatherMood.RAIN -> pool.rain
        WeatherMood.THUNDERSTORM -> pool.thunderstorm.ifEmpty { pool.rain }
        WeatherMood.HEATWAVE -> pool.heatwave
        WeatherMood.COLD -> pool.cold
        WeatherMood.CLOUDY -> pool.cloudy
        WeatherMood.CLEAR -> pool.clear
        WeatherMood.UNKNOWN -> emptyList()
      }

    val specialPool =
      when {
        dayOfWeek == DayOfWeek.FRIDAY && hourOfDay in 17..23 -> pool.fridayEvening
        dayOfWeek == DayOfWeek.MONDAY && hourOfDay in 8..11 -> pool.mondayMorning
        dayOfWeek == DayOfWeek.THURSDAY && hourOfDay in 10..21 -> pool.thursday
        else -> emptyList()
      }

    val timePool =
      when (slot) {
        TimeSlot.MORNING -> pool.morning
        TimeSlot.AFTERNOON -> pool.afternoon
        TimeSlot.EVENING -> pool.evening
        TimeSlot.NIGHT -> pool.night
        TimeSlot.QUIET -> emptyList()
      }

    val notableWeather =
      weather in setOf(WeatherMood.RAIN, WeatherMood.THUNDERSTORM, WeatherMood.HEATWAVE, WeatherMood.COLD)

    val orderedCandidates =
      when {
        notableWeather && weatherPool.isNotEmpty() && roll < 70 -> listOf(weatherPool, specialPool, timePool)
        specialPool.isNotEmpty() && roll < 50 -> listOf(specialPool, weatherPool, timePool)
        weatherPool.isNotEmpty() && roll < 30 -> listOf(weatherPool, timePool, specialPool)
        else -> listOf(timePool, weatherPool, specialPool)
      }

    for (group in orderedCandidates) {
      val fresh = group.filter { it.id !in recentIds }
      if (fresh.isNotEmpty()) {
        return fresh[abs(seed) % fresh.size]
      }
    }

    val allMessages = pool.all()
    val anyFresh = allMessages.filter { it.id !in recentIds }
    val finalPool = anyFresh.ifEmpty { allMessages }
    return finalPool[abs(seed) % finalPool.size]
  }

  private data class LocalePool(
    val morning: List<MoodNotificationMessage>,
    val afternoon: List<MoodNotificationMessage>,
    val evening: List<MoodNotificationMessage>,
    val night: List<MoodNotificationMessage>,
    val rain: List<MoodNotificationMessage> = emptyList(),
    val thunderstorm: List<MoodNotificationMessage> = emptyList(),
    val heatwave: List<MoodNotificationMessage> = emptyList(),
    val cold: List<MoodNotificationMessage> = emptyList(),
    val cloudy: List<MoodNotificationMessage> = emptyList(),
    val clear: List<MoodNotificationMessage> = emptyList(),
    val thursday: List<MoodNotificationMessage> = emptyList(),
    val fridayEvening: List<MoodNotificationMessage> = emptyList(),
    val mondayMorning: List<MoodNotificationMessage> = emptyList(),
  ) {
    fun all(): List<MoodNotificationMessage> =
      morning +
        afternoon +
        evening +
        night +
        rain +
        thunderstorm +
        heatwave +
        cold +
        cloudy +
        clear +
        thursday +
        fridayEvening +
        mondayMorning
  }

  private fun poolFor(locale: MoodLocale): LocalePool =
    when (locale) {
      MoodLocale.HINGLISH -> hinglishPool
      MoodLocale.ENGLISH -> englishPool
      MoodLocale.SPANISH -> spanishPool
      MoodLocale.PORTUGUESE -> portuguesePool
      MoodLocale.FRENCH -> frenchPool
      MoodLocale.GERMAN -> germanPool
      MoodLocale.INDONESIAN -> indonesianPool
      MoodLocale.JAPANESE -> japanesePool
    }

  private val hinglishPool =
    LocalePool(
      morning =
        listOf(
          MoodNotificationMessage("hi_m1", "Utho bhai, alarm ne haar maan li 😴", "Ab chai se pehle ek fresh gaana baja lo. Mood turant 2x ho jayega."),
          MoodNotificationMessage("hi_m2", "Subah subah kya vibe hai?", "Zero ads, full bass — din ki shuruat Thursday Music ke saath."),
          MoodNotificationMessage("hi_m3", "Aankh khuli ya abhi loading hai?", "Ek banger track suno, brain automatically boot ho jayega."),
        ),
      afternoon =
        listOf(
          MoodNotificationMessage("hi_a1", "Dopahar ki neend attacking? ⚔️", "Ek high-energy track aur lunch break sorted. Replay button bula raha hai."),
          MoodNotificationMessage("hi_a2", "3 baje wala slump aa gaya?", "Coffee nahi bhi hai to chalega, playlist ka tadka ready hai."),
          MoodNotificationMessage("hi_a3", "Kaam thoda slow, vibe thoda pro", "Headphones lagao aur boring afternoon ko soundtrack de do."),
        ),
      evening =
        listOf(
          MoodNotificationMessage("hi_e1", "Shaam ki chai ready hai? ☕", "Chai ke saath silent room illegal hai. Tap karo aur sunset vibe chalao."),
          MoodNotificationMessage("hi_e2", "Traffic me phanse ho kya? 🚗", "Horn sunne se better hai apna favourite chorus gao full volume me."),
          MoodNotificationMessage("hi_e3", "Din khatam, ab apna time", "College/office mode off, DJ Automix mode ON."),
        ),
      night =
        listOf(
          MoodNotificationMessage("hi_n1", "Overthinking band, headphones on 🎧", "Raat ke is waqt sirf good songs allowed hain — ex ke messages nahi."),
          MoodNotificationMessage("hi_n2", "Neend nahi aa rahi? 🌙", "Soft lo-fi chala dein? Pillow bhi bolega 'bhai kya sukoon hai'."),
          MoodNotificationMessage("hi_n3", "2 AM thoughts starter pack", "Light dim karo, living cover art dekho, aur bas vibe karo."),
        ),
      rain =
        listOf(
          MoodNotificationMessage("hi_r1", "Bahar baarish, andar bass 🌧️", "Window seat + chai + ek romantic classic. Mausam ne permission de di hai."),
          MoodNotificationMessage("hi_r2", "Arijit ko bula lein kya? ☕", "Itni acchi baarish me bina gaane baithe rehna paap hai bhai."),
          MoodNotificationMessage("hi_r3", "Baarish alert: feels incoming", "Pakode bane ya na bane, playlist ekdum kadak ready hai."),
        ),
      thunderstorm =
        listOf(
          MoodNotificationMessage("hi_t1", "Bijli kadak rahi hai, drop bhi? ⚡", "Mausam full filmy ho rakha hai — BGM bhi blockbuster hona chahiye."),
        ),
      heatwave =
        listOf(
          MoodNotificationMessage("hi_h1", "Garmi ne aukaat dikha di 🥵", "Bahar mat niklo, fan full karo aur thandi-thandi chill playlist chalao."),
          MoodNotificationMessage("hi_h2", "Dhoop level: tandoor ☀️", "Garmi ka ilaaj sirf cold drink aur cool lo-fi beats."),
        ),
      cold =
        listOf(
          MoodNotificationMessage("hi_c1", "Thand me rajai + slow reverb 🧣", "Bahar fog hai, andar sirf warm classics. Phone side rakho aur suno."),
          MoodNotificationMessage("hi_c2", "Chai garam, vibe naram ☕", "Itni thand me bed se nikalne ki galti mat karna — bas play dabao."),
        ),
      cloudy =
        listOf(
          MoodNotificationMessage("hi_cl1", "Aasmaan moody hai, tum bhi? ☁️", "Dhoop chhutti par hai, lo-fi chala ke mausam ka maza lo."),
        ),
      clear =
        listOf(
          MoodNotificationMessage("hi_s1", "Mausam mast, gaane blast ✨", "Aaj sky ekdum clean hai — bilkul tumhari playlist ki tarah."),
        ),
      thursday =
        listOf(
          MoodNotificationMessage("hi_thu1", "Aaj Thursday hai… apna din 🔥", "Thursday Music on Thursday? Vibe level maximum."),
          MoodNotificationMessage("hi_thu2", "Happy Thursday, legend!", "Weekend bas ek kadam door hai — tab tak ek killer mix sun lo."),
        ),
      fridayEvening =
        listOf(
          MoodNotificationMessage("hi_fri1", "Friday hai bhai, sad songs chhodo! 🎉", "DJ Automix ON karo — weekend officially start ho gaya hai."),
          MoodNotificationMessage("hi_fri2", "Weekend mode: UNLOCKED", "Volume up, stress down. Aaj full party playlist banti hai."),
        ),
      mondayMorning =
        listOf(
          MoodNotificationMessage("hi_mon1", "Monday se ladne ke liye anthem ready 💪", "Ek josh wala gaana lagao aur Monday ko surprise kar do."),
        ),
    )

  private val englishPool =
    LocalePool(
      morning =
        listOf(
          MoodNotificationMessage("en_m1", "Alarm lost the battle again? 😴", "Skip the snooze and hit play — coffee works faster with a good intro."),
          MoodNotificationMessage("en_m2", "Morning briefing: good vibes only", "Your brain is still buffering. One banger should fix it."),
          MoodNotificationMessage("en_m3", "Plot twist: mornings can slap", "Start the day ad-free with the playlist that actually gets you."),
        ),
      afternoon =
        listOf(
          MoodNotificationMessage("en_a1", "3 PM slump detected 🪫", "No meetings can survive a sneaky groove break. Tap play."),
          MoodNotificationMessage("en_a2", "Lunch was great, now the soundtrack", "Turn this quiet afternoon into a main-character montage."),
        ),
      evening =
        listOf(
          MoodNotificationMessage("en_e1", "Clock out, turn it up 🎧", "Today officially ended the moment your headphones went on."),
          MoodNotificationMessage("en_e2", "Golden hour needs a song", "Sunset sky + zero ads + Automix transitions. You earned this."),
        ),
      night =
        listOf(
          MoodNotificationMessage("en_n1", "Overthinking? Mute it. 🌙", "Put your late-night queue on before you text someone you shouldn't."),
          MoodNotificationMessage("en_n2", "Can't sleep club is open", "Dim the lights, watch the living cover glow, and unwind to lo-fi."),
        ),
      rain =
        listOf(
          MoodNotificationMessage("en_r1", "It's raining. You know the drill. 🌧️", "Main-character window gaze requires an acoustic or lo-fi track."),
          MoodNotificationMessage("en_r2", "Raindrop beat drop", "Perfect weather to pretend you're in a moody indie film."),
        ),
      thunderstorm =
        listOf(
          MoodNotificationMessage("en_t1", "Storm outside, thunder inside ⚡", "Dramatic skies deserve an equally dramatic chorus."),
        ),
      heatwave =
        listOf(
          MoodNotificationMessage("en_h1", "Too hot to function 🥵", "Stay indoors, hydrate, and cool down with chill summer beats."),
        ),
      cold =
        listOf(
          MoodNotificationMessage("en_c1", "Sweater weather unlocked 🧣", "Blanket on, volume gentle, cozy playlist queued up."),
        ),
      cloudy =
        listOf(
          MoodNotificationMessage("en_cl1", "Grey skies, great acoustics ☁️", "Cloudy weather hits different with mellow favorites."),
        ),
      clear =
        listOf(
          MoodNotificationMessage("en_s1", "Clear skies, loud vibes ✨", "Today's forecast: 100% chance of replaying that one track."),
        ),
      thursday =
        listOf(
          MoodNotificationMessage("en_thu1", "It's literally Thursday 🎶", "You have to play something on Thursday Music today. We don't make the rules."),
        ),
      fridayEvening =
        listOf(
          MoodNotificationMessage("en_fri1", "Friday night, Automix tight 🎉", "Close the laptop and let the DJ transitions carry the weekend."),
        ),
      mondayMorning =
        listOf(
          MoodNotificationMessage("en_mon1", "Surviving Monday takes an anthem 💪", "Press play before your inbox opens."),
        ),
    )

  private val spanishPool =
    LocalePool(
      morning = listOf(MoodNotificationMessage("es_m1", "¿Ya despertaste o sigues cargando? ☕", "Pon un temazo antes de que te atrape el lunes (o cualquier día).")),
      afternoon = listOf(MoodNotificationMessage("es_a1", "Bajón de la tarde detectado", "Un buen ritmo levanta el ánimo más rápido que el café.")),
      evening = listOf(MoodNotificationMessage("es_e1", "Atardecer + auriculares = terapia 🎧", "Cierra el día con música sin anuncios.")),
      night = listOf(MoodNotificationMessage("es_n1", "¿Insomnio o ganas de vibrar? 🌙", "Baja la luz y deja sonar algo suave.")),
      rain = listOf(MoodNotificationMessage("es_r1", "Está lloviendo… ya sabes qué toca 🌧️", "Modo película indie activado. Dale play.")),
      heatwave = listOf(MoodNotificationMessage("es_h1", "Hace un calor nivel horno 🥵", "Refréscate con una playlist chill.")),
      cold = listOf(MoodNotificationMessage("es_c1", "Día de manta y buena música 🧣", "Calienta el ambiente con tus clásicos.")),
      thursday = listOf(MoodNotificationMessage("es_thu1", "¡Es jueves, toca Thursday Music! 🎶", "El fin de semana ya se asoma.")),
      fridayEvening = listOf(MoodNotificationMessage("es_fri1", "¡Por fin viernes! 🎉", "Sube el volumen y activa el DJ Automix.")),
    )

  private val portuguesePool =
    LocalePool(
      morning = listOf(MoodNotificationMessage("pt_m1", "Acordou ou ainda tá carregando? ☕", "Começa o dia com um som sem anúncios.")),
      afternoon = listOf(MoodNotificationMessage("pt_a1", "Bateu aquele sono da tarde?", "Aperta o play e deixa o grave resolver.")),
      evening = listOf(MoodNotificationMessage("pt_e1", "Fim de expediente, hora da vibe 🎧", "Fone no ouvido e estresse fora.")),
      night = listOf(MoodNotificationMessage("pt_n1", "Madrugada e pensamentos soltos? 🌙", "Um lo-fi suave cai perfeitamente agora.")),
      rain = listOf(MoodNotificationMessage("pt_r1", "Tá chovendo… clima perfeito 🌧️", "Café quente + playlist calma = zero defeitos.")),
      heatwave = listOf(MoodNotificationMessage("pt_h1", "Calor de derreter até o grave 🥵", "Bebe água e solta uma vibe leve.")),
      cold = listOf(MoodNotificationMessage("pt_c1", "Friozinho pede som aconchegante 🧣", "Cobertor pronto, música pronta.")),
      thursday = listOf(MoodNotificationMessage("pt_thu1", "Hoje é quinta — nosso dia! 🎶", "Quase sextou, já vai aquecendo a playlist.")),
      fridayEvening = listOf(MoodNotificationMessage("pt_fri1", "Sextou de verdade! 🎉", "Ativa o Automix e deixa o som rolar.")),
    )

  private val frenchPool =
    LocalePool(
      morning = listOf(MoodNotificationMessage("fr_m1", "Bien réveillé(e) ? ☕", "Un bon morceau vaut mieux qu'un deuxième réveil.")),
      afternoon = listOf(MoodNotificationMessage("fr_a1", "Coup de mou de l'après-midi ?", "Monte le son, ça repart tout seul.")),
      evening = listOf(MoodNotificationMessage("fr_e1", "Fin de journée, casque vissé 🎧", "Zéro pub, juste ta vibe du soir.")),
      night = listOf(MoodNotificationMessage("fr_n1", "Insomnie ou ambiance nocturne ? 🌙", "Quelques notes calmes pour déconnecter.")),
      rain = listOf(MoodNotificationMessage("fr_r1", "Il pleut… ambiance cinéma 🌧️", "C'est le moment idéal pour ta playlist douce.")),
      heatwave = listOf(MoodNotificationMessage("fr_h1", "Chaleur intense 🥵", "Reste au frais avec un son chill.")),
      cold = listOf(MoodNotificationMessage("fr_c1", "Temps de plaid et de musique 🧣", "Lance tes classiques bien au chaud.")),
      thursday = listOf(MoodNotificationMessage("fr_thu1", "C'est jeudi sur Thursday Music 🎶", "Le week-end n'est plus très loin.")),
      fridayEvening = listOf(MoodNotificationMessage("fr_fri1", "Vendredi soir activé ! 🎉", "Laisse l'Automix enchaîner les hits.")),
    )

  private val germanPool =
    LocalePool(
      morning = listOf(MoodNotificationMessage("de_m1", "Schon wach oder noch im Ladebildschirm? ☕", "Ein guter Track startet den Tag besser als der Wecker.")),
      afternoon = listOf(MoodNotificationMessage("de_a1", "Nachmittagstief im Anflug?", "Kopfhörer auf, Stimmung hoch.")),
      evening = listOf(MoodNotificationMessage("de_e1", "Feierabend = Musik an 🎧", "Ohne Werbung direkt in den Abend starten.")),
      night = listOf(MoodNotificationMessage("de_n1", "Kopf noch wach? 🌙", "Entspannte Lo-Fi-Vibes zum Runterkommen.")),
      rain = listOf(MoodNotificationMessage("de_r1", "Regen draußen, guter Sound drinnen 🌧️", "Perfektes Wetter für deine chillige Playlist.")),
      heatwave = listOf(MoodNotificationMessage("de_h1", "Sommerhitze am Limit 🥵", "Ab in den Schatten mit entspannten Beats.")),
      cold = listOf(MoodNotificationMessage("de_c1", "Kalt draußen, warm im Ohr 🧣", "Decke drüber und Lieblingssongs laufen lassen.")),
      thursday = listOf(MoodNotificationMessage("de_thu1", "Donnerstag ist Thursday-Music-Tag 🎶", "Das Wochenende winkt schon.")),
      fridayEvening = listOf(MoodNotificationMessage("de_fri1", "Freitagabend! 🎉", "DJ Automix an und Lautstärke hoch.")),
    )

  private val indonesianPool =
    LocalePool(
      morning = listOf(MoodNotificationMessage("id_m1", "Udah bangun atau masih loading? ☕", "Putar satu lagu dulu biar mood langsung naik.")),
      afternoon = listOf(MoodNotificationMessage("id_a1", "Ngantuk siang mulai menyerang?", "Colok earphone, putar lagu andalanmu.")),
      evening = listOf(MoodNotificationMessage("id_e1", "Sore santai, bebas iklan 🎧", "Pulang kerja makin enak ditemani playlist favorit.")),
      night = listOf(MoodNotificationMessage("id_n1", "Overthinking lagi? Mute dulu 🌙", "Ganti suasana malam pakai lo-fi santai.")),
      rain = listOf(MoodNotificationMessage("id_r1", "Hujan di luar, lagu enak di dalam 🌧️", "Cocok banget buat santai sambil ngopi.")),
      heatwave = listOf(MoodNotificationMessage("id_h1", "Panasnya nggak santai 🥵", "Ngadem dulu sambil putar beat yang adem.")),
      cold = listOf(MoodNotificationMessage("id_c1", "Lagi dingin, enaknya dengerin lagu hangat 🧣", "Selimutan terus pencet play.")),
      thursday = listOf(MoodNotificationMessage("id_thu1", "Hari Kamis, saatnya Thursday Music 🎶", "Weekend tinggal selangkah lagi.")),
      fridayEvening = listOf(MoodNotificationMessage("id_fri1", "Akhirnya Jumat malam! 🎉", "Gas nyalain DJ Automix.")),
    )

  private val japanesePool =
    LocalePool(
      morning = listOf(MoodNotificationMessage("ja_m1", "おはよう、まだ読み込み中？ ☕", "まずはお気に入りの1曲で気分を上げよう。")),
      afternoon = listOf(MoodNotificationMessage("ja_a1", "午後の眠気、襲来中？", "1曲再生するだけでリセット完了。")),
      evening = listOf(MoodNotificationMessage("ja_e1", "おつかれさま、音楽の時間 🎧", "広告なしでゆっくり夜に切り替えよう。")),
      night = listOf(MoodNotificationMessage("ja_n1", "眠れない夜のお供に 🌙", "やさしいローファイでひと息つこう。")),
      rain = listOf(MoodNotificationMessage("ja_r1", "雨の日は音楽が似合う 🌧️", "窓の外を眺めながら1曲どう？")),
      heatwave = listOf(MoodNotificationMessage("ja_h1", "暑すぎる今日は涼しいビートを 🥵", "水分補給して、チルなプレイリストをどうぞ。")),
      cold = listOf(MoodNotificationMessage("ja_c1", "寒い日はあったかい音楽を 🧣", "毛布にくるまって再生ボタンを押そう。")),
      thursday = listOf(MoodNotificationMessage("ja_thu1", "今日は木曜日 — Thursday Musicの日 🎶", "週末まであと少し。")),
      fridayEvening = listOf(MoodNotificationMessage("ja_fri1", "やっと金曜の夜！ 🎉", "Automixをオンにして気分を上げよう。")),
    )
}
