package echo.music.iad1tya.lyrics

import echo.music.iad1tya.constants.PreferredLyricsProvider

object LyricsProviderRegistry {
  private val providerMap =
    mapOf(
      "LastWaveOriginals" to LastWaveOriginalsLyricsProvider,
      "LrcRed" to LrcRedLyricsProvider,
      "BiniLyrics" to BiniLyricsProvider,
      "AppleMusic" to AppleMusicLyricsProvider,
      "LyricsPlus" to LyricsPlusLyricsProvider,
      "YouLyPlus" to YouLyPlusLyricsProvider,
      "Paxsenix" to PaxSenixLyricsProvider,
      "BetterLyrics" to BetterLyricsProvider,
      "Unison" to UnisonLyricsProvider,
      "NetEase" to NetEaseLyricsProvider,
      "SimpMusic" to SimpMusicLyricsProvider,
      "LrcLib" to LrcLibLyricsProvider,
      "Kugou" to KuGouLyricsProvider,
      "YouTubeSubtitle" to YouTubeSubtitleLyricsProvider,
      "Megalobiz" to MegalobizLyricsProvider,
      "YouTubeMusic" to YouTubeLyricsProvider,
      "Genius" to GeniusLyricsProvider,
    )

  val providerNames = providerMap.keys.toList()

  fun getProviderByName(name: String): LyricsProvider? = providerMap[name]

  fun orderedProviderNames(orderString: String): List<String> {
    if (orderString.isBlank()) return getDefaultProviderOrder()
    val saved = orderString.split(",").map { it.trim() }.filter { it in providerNames }.distinct()
    return saved + getDefaultProviderOrder().filter { it !in saved }
  }

  /**
   * Selects the best lyrics provider strictly by sync tier first:
   * WORD_SYNC > LINE_SYNC > UNSYNCED, respecting user order within each tier.
   * Never locks onto an unsynced or line-synced hit while a higher-tier provider may still answer.
   */
  fun chooseProvider(
    order: List<String>,
    outcomes: Map<String, ProviderOutcome>,
  ): ProviderChoice {
    val allSettled = order.all { outcomes[it] != null }
    for (name in order) {
      when (outcomes[name]) {
        null -> return ProviderChoice.Pending
        ProviderOutcome.WORD_SYNC -> return ProviderChoice.Selected(name)
        ProviderOutcome.SYNCED,
        ProviderOutcome.UNSYNCED,
        ProviderOutcome.FAILED -> continue
      }
    }
    if (!allSettled) return ProviderChoice.Pending
    for (name in order) {
      if (outcomes[name] == ProviderOutcome.SYNCED) return ProviderChoice.Selected(name)
    }
    for (name in order) {
      if (outcomes[name] == ProviderOutcome.UNSYNCED) return ProviderChoice.Selected(name)
    }
    return ProviderChoice.None
  }

  fun deserializeProviderOrder(orderString: String): List<String> {
    if (orderString.isBlank()) return getDefaultProviderOrder()
    return orderString.split(",").map { it.trim() }.filter { it in providerNames }
  }

  fun serializeProviderOrder(providers: List<String>): String =
    providers.filter { it in providerNames }.joinToString(",")

  fun getDefaultProviderOrder(): List<String> =
    listOf(
      "LastWaveOriginals",
      "LrcRed",
      "BiniLyrics",
      "AppleMusic",
      "LyricsPlus",
      "YouLyPlus",
      "BetterLyrics",
      "Paxsenix",
      "Unison",
      "NetEase",
      "Kugou",
      "SimpMusic",
      "LrcLib",
      "YouTubeSubtitle",
      "Megalobiz",
      "YouTubeMusic",
      "Genius",
    )

  fun getOrderedProviders(orderString: String): List<LyricsProvider> =
    deserializeProviderOrder(orderString).mapNotNull { getProviderByName(it) }

  fun getProviderNameForEnum(enum: PreferredLyricsProvider): String =
    when (enum) {
      PreferredLyricsProvider.LRCLIB -> "LrcLib"
      PreferredLyricsProvider.KUGOU -> "Kugou"
      PreferredLyricsProvider.BETTER_LYRICS -> "BetterLyrics"
      PreferredLyricsProvider.SIMPMUSIC -> "SimpMusic"
      PreferredLyricsProvider.YOULYPLUS -> "YouLyPlus"
      PreferredLyricsProvider.PAXSENIX -> "Paxsenix"
      PreferredLyricsProvider.UNISON -> "Unison"
    }

  fun getDisplayName(name: String): String =
    when (name) {
      "LastWaveOriginals" -> "LastWave Originals"
      "LrcRed" -> "LRC.red"
      "BiniLyrics" -> "BiniLyrics"
      "AppleMusic" -> "Apple Music"
      "LyricsPlus" -> "LyricsPlus"
      "YouLyPlus" -> "YouLyPlus"
      "Paxsenix" -> "PaxSenix"
      "BetterLyrics" -> "Better Lyrics"
      "Unison" -> "Unison"
      "NetEase" -> "NetEase"
      "SimpMusic" -> "SimpMusic"
      "LrcLib" -> "LrcLib"
      "Kugou" -> "KuGou"
      "YouTubeSubtitle" -> "YouTube Subtitle"
      "Megalobiz" -> "Megalobiz"
      "YouTubeMusic" -> "YouTube Music"
      "Genius" -> "Genius"
      else -> name
    }
}

enum class ProviderOutcome {
  WORD_SYNC,
  SYNCED,
  UNSYNCED,
  FAILED,
}

sealed interface ProviderChoice {
  data object Pending : ProviderChoice

  data class Selected(val name: String) : ProviderChoice

  data object None : ProviderChoice
}
