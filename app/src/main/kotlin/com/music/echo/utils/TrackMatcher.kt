package echo.music.iad1tya.utils

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

/**
 * Shared Unicode-aware track, language, version, and video candidate matcher adapted from
 * LastWave-native (GPL-3.0). Ensures addon audio (Monochrome/JioSaavn/HTTP addons) and music
 * videos/canvases never silently resolve to a different song, artist, remix, live take, or dubbed
 * language cut.
 */
object TrackMatcher {
  private val LATIN_DIACRITICS = Regex("(?<=\\p{Script=Latin})\\p{M}+")
  private val ARABIC_ALEF = Regex("[أإآٱ]")
  private val ARABIC_TASHKEEL = Regex("[\u064B-\u0655\u0670]")
  private val NON_WORD = Regex("[^\\p{L}\\p{N}\\p{M}]+")
  private val MULTI_SPACE = Regex("\\s+")

  private val ARTIST_SEPARATOR =
    Regex("""\s*(?:,|&|/|;|\||\bfeat\.?\b|\bft\.?\b|\bfeaturing\b|\bwith\b|\bx\b|\band\b|\bvs\.?\b)\s*""", RegexOption.IGNORE_CASE)

  private val FEATURING_CLAUSE = Regex("""(?i)[(\[]\s*(?:feat(?:uring)?|ft)\.?\s+.*?[)\]]|\s+(?:feat|ft|featuring)\.?\s+.*$""")
  private val SOUNDTRACK_CLAUSE =
    Regex("""(?i)[(\[]\s*(?:from\s+["“']?|ost\b|original\s+(?:motion\s+picture\s+)?soundtrack)[^)\]]*[)\]]""")
  private val PACKAGING_CLAUSE =
    Regex("""(?i)[(\[]\s*(?:official\s*)?(?:music\s*)?(?:audio|video|visuali[sz]er|lyrics?\s*video|lyrics?|mv|m/v|hd|hq|4k|full\s*song|full\s*audio|explicit|clean|bonus\s*track|deluxe(?:\s*edition)?)\s*[)\]]""")

  private val LANGUAGE_ALIASES =
    mapOf(
      "panjabi" to "punjabi",
      "bangla" to "bengali",
      "oriya" to "odia",
      "sinhalese" to "sinhala",
      "espanol" to "spanish",
      "francais" to "french",
      "deutsch" to "german",
      "italiano" to "italian",
      "portugues" to "portuguese",
      "farsi" to "persian",
      "filipino" to "tagalog",
    )

  val LANGUAGE_TOKENS: Set<String> =
    setOf(
      "telugu", "tamil", "hindi", "kannada", "malayalam", "punjabi", "marathi",
      "gujarati", "bengali", "bhojpuri", "odia", "oriya", "assamese", "urdu",
      "sanskrit", "haryanvi", "rajasthani", "nepali", "sinhala", "sinhalese",
      "english", "spanish", "espanol", "french", "francais", "german", "deutsch",
      "italian", "italiano", "portuguese", "portugues", "japanese", "korean",
      "chinese", "mandarin", "cantonese", "arabic", "turkish", "persian", "farsi",
      "russian", "indonesian", "malay", "thai", "vietnamese", "tagalog", "filipino",
    )

  private val SCRIPTS: Map<Character.UnicodeScript, Set<String>> =
    mapOf(
      Character.UnicodeScript.TELUGU to setOf("telugu"),
      Character.UnicodeScript.TAMIL to setOf("tamil"),
      Character.UnicodeScript.KANNADA to setOf("kannada"),
      Character.UnicodeScript.MALAYALAM to setOf("malayalam"),
      Character.UnicodeScript.GURMUKHI to setOf("punjabi"),
      Character.UnicodeScript.GUJARATI to setOf("gujarati"),
      Character.UnicodeScript.BENGALI to setOf("bengali", "assamese"),
      Character.UnicodeScript.DEVANAGARI to
        setOf("hindi", "marathi", "nepali", "sanskrit", "bhojpuri", "haryanvi", "rajasthani"),
      Character.UnicodeScript.HANGUL to setOf("korean"),
      Character.UnicodeScript.HIRAGANA to setOf("japanese"),
      Character.UnicodeScript.KATAKANA to setOf("japanese"),
    )

  val TAKE_WORDS: Set<String> =
    setOf(
      "live", "remix", "remixes", "rmx", "karaoke", "cover", "instrumental",
      "slowed", "sped", "spedup", "nightcore", "acoustic", "demo", "extended",
      "unplugged", "rerecorded", "vip", "8d", "boosted", "bassboosted", "lofi",
      "reverb", "rework", "bootleg", "flip", "mashup", "medley", "reprise",
      "acapella", "acappella", "orchestral", "symphonic", "concert",
      "vivo", "acustico", "acoustique", "akustik", "canli",
      "ライブ", "カバー", "リミックス", "アコースティック", "カラオケ",
      "라이브", "커버", "리믹스", "어쿠스틱",
      "مباشر", "ريمكس", "लाइव", "कवर", "रीमिक्स", "现场", "翻唱", "混音", "лайв", "кавер", "ремикс",
    )

  private val NOISE_WORDS =
    setOf(
      "official", "audio", "video", "visualizer", "visualiser", "lyrics", "lyric",
      "lyrical", "hd", "hq", "4k", "track", "music", "ost", "soundtrack", "full",
      "song", "songs", "mv", "topic", "the", "and", "from", "feat", "ft", "featuring", "with",
    )

  private val RECORD_LABELS =
    setOf(
      "tseries", "tips", "tipsmusic", "saregama", "sonymusic", "sonymusicindia",
      "zeemusic", "zeemusiccompany", "yrf", "yashrajfilms", "universal", "musicindia",
      "warner", "adityamusic", "timesmusic", "laharimusic", "speedrecords", "venus",
      "eros", "erosnow", "geetmp3", "whitehillmusic", "vyrloriginals", "desimusicfactory",
    )

  private val UNRELATED_VIDEO_WORDS =
    setOf(
      "bgmi", "pubg", "freefire", "game", "gameplay", "gaming", "gamer", "montage",
      "fortnite", "minecraft", "valorant", "gta", "roblox", "playthrough", "walkthrough",
      "esports", "tournament", "amv", "fmv", "edit", "edits", "status", "tiktok",
      "reels", "reaction", "review", "bts", "teaser", "trailer", "promo", "short", "shorts",
      "karaoke", "instrumental", "choreography", "dance", "parody", "tribute", "jukebox",
      "scene", "scenes", "dialogue", "episode", "making", "behind",
    )

  private val STATIC_VIDEO_WORDS =
    setOf("audio", "visualizer", "visualiser", "topic", "static", "lyric", "lyrics", "testo", "letra", "paroles")

  fun normalize(value: String): String {
    val nfd = Normalizer.normalize(value.lowercase(Locale.ROOT).replace("$", "s"), Normalizer.Form.NFD)
    val stripped = nfd.replace(LATIN_DIACRITICS, "")
    val composed = Normalizer.normalize(stripped, Normalizer.Form.NFKC)
    val folded =
      if (composed.none { it in '\u0600'..'\u06FF' }) composed
      else composed
        .replace(ARABIC_ALEF, "ا")
        .replace('ؤ', 'و')
        .replace('ئ', 'ي')
        .replace('ة', 'ه')
        .replace('ى', 'ي')
        .replace(ARABIC_TASHKEEL, "")
    return folded.replace(NON_WORD, " ").replace(MULTI_SPACE, " ").trim()
  }

  fun baseTitle(raw: String): String =
    raw
      .substringBefore(" | ")
      .substringBefore(" // ")
      .replace(FEATURING_CLAUSE, " ")
      .replace(SOUNDTRACK_CLAUSE, " ")
      .replace(PACKAGING_CLAUSE, " ")
      .replace(MULTI_SPACE, " ")
      .trim()

  fun tokens(value: String): Set<String> =
    normalize(value).split(' ').filter { it.isNotBlank() && it !in NOISE_WORDS }.toSet()

  fun namedLanguages(text: String): Set<String> =
    normalize(text).split(' ').mapNotNullTo(LinkedHashSet()) { word ->
      LANGUAGE_ALIASES[word] ?: word.takeIf { it in LANGUAGE_TOKENS }
    }

  fun languagesOf(text: String): Set<String> {
    val named = namedLanguages(text)
    return text.mapNotNullTo(HashSet()) { SCRIPTS[Character.UnicodeScript.of(it.code)] }
      .filter { possible -> possible.none(named::contains) }
      .fold(named) { acc, set -> acc + set }
  }

  fun hasLanguageConflict(a: String, b: String): Boolean {
    val left = languagesOf(a)
    if (left.isEmpty()) return false
    val right = languagesOf(b)
    return right.isNotEmpty() && left.none(right::contains)
  }

  fun isSameTake(candidateTitle: String, wantedTitle: String, vararg artists: String): Boolean {
    val ignore = artists.flatMap { normalize(it).split(' ') }.toSet()
    fun takes(t: String) = normalize(t).split(' ').filter { it in TAKE_WORDS && it !in ignore }.toSet()
    return takes(candidateTitle) == takes(wantedTitle)
  }

  fun isRecordLabel(channel: String): Boolean {
    val compact = normalize(channel).replace(" ", "")
    return RECORD_LABELS.any { compact == it || (it.length >= 4 && compact.contains(it)) }
  }

  fun artistAgrees(
    wantedArtist: String,
    candidateArtist: String,
    candidateTitle: String = "",
  ): Boolean {
    val wantedParts =
      wantedArtist.split(ARTIST_SEPARATOR)
        .map { normalize(it).replace(" ", "") }
        .filter { it.length >= 2 }
    if (wantedParts.isEmpty()) return true
    val candArtistCompact = normalize(candidateArtist).replace(" ", "")
    val candTitleCompact = normalize(candidateTitle).replace(" ", "")
    if (candArtistCompact.isNotEmpty()) {
      val candParts =
        candidateArtist.split(ARTIST_SEPARATOR)
          .map { normalize(it).replace(" ", "") }
          .filter { it.length >= 2 }
      if (wantedParts.any { w -> candParts.any { c -> c == w || (minOf(c.length, w.length) >= 4 && (c.contains(w) || w.contains(c))) } }) {
        return true
      }
      if (isRecordLabel(candidateArtist) && candTitleCompact.isNotEmpty()) {
        return wantedParts.any { w -> w.length >= 3 && candTitleCompact.contains(w) }
      }
    }
    return false
  }

  /**
   * Strict audio-track matcher used by Monochrome, JioSaavn, and HTTP addons.
   * Rejects wrong titles, wrong artists, different takes (remix/live/cover/slowed/etc.),
   * language-dub conflicts, and mismatched durations (> maxDurationDiffSec when both known).
   */
  fun scoreAudioCandidate(
    wantedTitle: String,
    wantedArtist: String,
    expectedDurationSec: Int?,
    candidateTitle: String,
    candidateArtist: String,
    candidateDurationSec: Int?,
    candidateAlbum: String? = null,
    maxDurationDiffSec: Int = 6,
    preferExplicit: Boolean? = null,
    candidateExplicit: Boolean? = null,
  ): Int? {
    if (wantedTitle.isBlank() || candidateTitle.isBlank()) return null

    // 1. Take consistency (studio vs remix/live/slowed/karaoke/instrumental/cover).
    if (!isSameTake(candidateTitle, wantedTitle, wantedArtist, candidateArtist)) return null

    // 2. Language conflict (stops dubbed soundtrack swaps like Hindi vs Tamil/Telugu).
    val wantLangCtx = wantedTitle
    val candLangCtx = "$candidateTitle ${candidateAlbum.orEmpty()}"
    if (hasLanguageConflict(wantLangCtx, candLangCtx)) return null

    // 3. Duration gate (when both sides know runtime).
    if (expectedDurationSec != null && expectedDurationSec > 0 &&
      candidateDurationSec != null && candidateDurationSec > 0
    ) {
      if (abs(candidateDurationSec - expectedDurationSec) > maxDurationDiffSec) return null
    }

    // 4. Title match (whole base-token agreement or strong Unicode similarity).
    val wantBase = normalize(baseTitle(wantedTitle)).ifBlank { normalize(wantedTitle) }
    val candBase = normalize(baseTitle(candidateTitle)).ifBlank { normalize(candidateTitle) }
    if (wantBase.isBlank() || candBase.isBlank()) return null
    val wantTok = tokens(wantBase)
    val candTok = tokens(candBase)
    val exactBase = wantBase == candBase
    val subsetOk =
      wantTok.isNotEmpty() && candTok.isNotEmpty() &&
        (wantTok.all { it in candTok } || candTok.all { it in wantTok }) &&
        minOf(wantTok.size, candTok.size).toDouble() / maxOf(wantTok.size, candTok.size) >= 0.6
    val sim = similarity(wantBase, candBase)
    if (!exactBase && !subsetOk && sim < 75) return null

    // 5. Artist gate (when requested artist is non-empty and not a record label).
    val wantArtistClean = wantedArtist.removeSuffix(" - Topic").trim()
    val artistOk =
      wantArtistClean.isBlank() ||
        isRecordLabel(wantArtistClean) ||
        artistAgrees(wantArtistClean, candidateArtist, candidateTitle)
    if (!artistOk) return null

    var score = if (exactBase) 200 else maxOf(sim, if (subsetOk) 120 else 0)
    if (artistOk && wantArtistClean.isNotBlank()) score += 100
    if (expectedDurationSec != null && expectedDurationSec > 0 &&
      candidateDurationSec != null && candidateDurationSec > 0
    ) {
      val diff = abs(candidateDurationSec - expectedDurationSec)
      score += when {
        diff <= 2 -> 80
        diff <= 5 -> 40
        else -> 10
      }
    }
    if (namedLanguages(wantLangCtx).isEmpty() && namedLanguages(candLangCtx).isNotEmpty()) {
      score -= 80
    }
    if (preferExplicit != null && candidateExplicit != null && preferExplicit == candidateExplicit) {
      score += 60
    }
    return score
  }

  /**
   * Strict music-video candidate scorer (used by YouTubeVideoCanvasProvider).
   * Enforces exact base-title words, take consistency, word-boundary negative keywords,
   * and an artist/label/Vevo gate — never allowing a random song with "official video" to pass.
   */
  fun scoreVideoCandidate(
    candidateTitle: String,
    candidateChannel: String,
    candidateDurationSec: Int?,
    wantedTitle: String,
    wantedArtist: String,
    expectedDurationSec: Int?,
  ): Int? {
    val wantedTokens = tokens(baseTitle(wantedTitle)).ifEmpty { tokens(wantedTitle) }
    if (wantedTokens.isEmpty()) return null
    val titleNorm = normalize(candidateTitle)
    val words = titleNorm.split(' ').filter { it.isNotBlank() }.toSet()
    if (!words.containsAll(wantedTokens)) return null

    if (!isSameTake(candidateTitle, wantedTitle, wantedArtist, candidateChannel)) return null
    val wantedWordsAll = normalize(wantedTitle).split(' ').toSet()
    if (hasLanguageConflict(wantedTitle, candidateTitle)) return null

    // Word-boundary negative checks (prevents "edit" matching "credits", "dj" matching "djakarta").
    if (UNRELATED_VIDEO_WORDS.any { it in words && it !in wantedWordsAll }) return null
    if (STATIC_VIDEO_WORDS.any { it in words && it !in wantedWordsAll }) return null
    if ("free fire" in titleNorm || "e sports" in titleNorm || "behind the scenes" in titleNorm) return null
    if (candidateChannel.contains("- Topic", ignoreCase = true)) return null

    val channelCompact = normalize(candidateChannel).replace(" ", "")
    if ("gaming" in channelCompact || "gamer" in channelCompact) return null
    val titleCompact = titleNorm.replace(" ", "")
    val fromLabel = isRecordLabel(candidateChannel)
    val isVevo = "vevo" in channelCompact
    val artistClean = wantedArtist.removeSuffix(" - Topic").trim()
    val artists = artistClean.split(ARTIST_SEPARATOR).map { normalize(it).replace(" ", "") }.filter { it.length >= 2 }
    val artistOwnsChannel =
      artists.isNotEmpty() &&
        (artists.any { it in channelCompact } || (channelCompact.length >= 3 && channelCompact in normalize(artistClean).replace(" ", "")))
    val artistInTitle = artists.any { it.length >= 3 && it in titleCompact }

    // Trusted uploader or clear artist match required — copied "Official Video" titles never pass alone.
    if (!artistOwnsChannel && !fromLabel && !isVevo) return null
    if (artists.isNotEmpty() && !artistOwnsChannel && !artistInTitle) return null

    var score = 40
    if (artistOwnsChannel) score += 40 else if (artistInTitle) score += 20
    if (isVevo) score += 35
    if (fromLabel) score += 20 else if ("official" in channelCompact) score += 15
    if ("official music video" in titleNorm || "official video" in titleNorm || "official mv" in titleNorm) {
      score += 45
    } else if ("music video" in titleNorm || "video song" in titleNorm || "full video" in titleNorm || "mv" in words) {
      score += 25
    }

    if (expectedDurationSec != null && expectedDurationSec > 30 &&
      candidateDurationSec != null && candidateDurationSec > 0
    ) {
      val diff = abs(candidateDurationSec - expectedDurationSec)
      if (diff > 90) return null
      score += when {
        diff <= 15 -> 15
        diff <= 45 -> 5
        else -> 0
      }
    }
    return score
  }

  private fun similarity(a: String, b: String): Int {
    if (a == b) return 100
    if (a.isBlank() || b.isBlank()) return 0
    if (a.contains(b) || b.contains(a)) {
      val hasNonLatin = a.any { it.isLetter() && it !in 'a'..'z' } || b.any { it.isLetter() && it !in 'a'..'z' }
      val ratio = minOf(a.length, b.length) * 100 / maxOf(a.length, b.length)
      if (ratio >= (if (hasNonLatin) 45 else 75)) return maxOf(85, ratio)
    }
    val ta = tokens(a)
    val tb = tokens(b)
    if (ta.isEmpty() || tb.isEmpty()) return 0
    return (200 * ta.intersect(tb).size) / (ta.size + tb.size)
  }
}
