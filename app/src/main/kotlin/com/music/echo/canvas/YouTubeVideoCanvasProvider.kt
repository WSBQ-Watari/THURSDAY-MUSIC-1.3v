package echo.music.iad1tya.canvas

import com.music.innertube.NewPipeExtractor
import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import com.music.innertube.models.YouTubeClient
import echo.music.iad1tya.utils.TrackMatcher
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

object YouTubeVideoCanvasProvider {
  private const val TAG = "YouTubeVideoCanvasProvider"
  /** An album track on YouTube Music: its video is the still cover. */
  private const val STATIC_ART_TYPE = "MUSIC_VIDEO_TYPE_ATV"
  private const val MIN_VIDEO_SCORE = 75
  private val cache = ConcurrentHashMap<String, CanvasArtwork>()

  private suspend fun findOfficialVideoId(
    title: String,
    artist: String,
    expectedDurationSec: Int? = null,
  ): String? {
    val cleanTitle = TrackMatcher.baseTitle(title).ifBlank { title.trim() }
    val cleanArtist =
      artist
        .removeSuffix(" - Topic")
        .split(',', '&', 'x', 'X', '/', ';')
        .firstOrNull()
        ?.trim() ?: artist.trim()

    val queries =
      listOf(
        "\"$cleanTitle\" $cleanArtist official music video",
        "\"$cleanTitle\" $cleanArtist official video",
        "$cleanTitle $cleanArtist official video",
      )

    for (query in queries) {
      try {
        val result = YouTube.search(query, YouTube.SearchFilter.FILTER_VIDEO).getOrNull()
        val items = result?.items.orEmpty()

        val scored =
          items.mapNotNull { item ->
            val song = item as? SongItem
            val channel = song?.artists?.joinToString(", ") { it.name }.orEmpty()
            val durSec = song?.duration?.takeIf { it > 0 }
            val baseScore =
              TrackMatcher.scoreVideoCandidate(
                candidateTitle = item.title,
                candidateChannel = channel,
                candidateDurationSec = durSec,
                wantedTitle = title,
                wantedArtist = artist,
                expectedDurationSec = expectedDurationSec,
              ) ?: return@mapNotNull null

            val bonus = if (song?.isVideoSong == true) 25 else 0
            val total = baseScore + bonus
            if (total >= MIN_VIDEO_SCORE && item.id.isNotBlank()) item to total else null
          }

        val best = scored.maxByOrNull { it.second }?.first
        if (best != null) {
          Timber.tag(TAG).d("Found verified official video: '${best.title}' with id=${best.id}")
          return best.id
        }
      } catch (e: Exception) {
        Timber.tag(TAG).w(e, "Error searching for official video query: $query")
      }
    }
    return null
  }

  suspend fun getCanvasForVideo(
    videoId: String,
    title: String? = null,
    artist: String? = null,
    durationSec: Long? = null,
  ): CanvasArtwork? {
    if (videoId.isBlank() || videoId.length < 5) return null
    cache[videoId]?.let {
      return it
    }

    return withContext(Dispatchers.IO) {
      val officialVideoId =
        if (!title.isNullOrBlank()) {
          findOfficialVideoId(title, artist.orEmpty(), durationSec?.takeIf { it > 0 }?.toInt())
        } else null

      val targetVideoId = officialVideoId ?: videoId
      Timber.tag(TAG)
        .d("Resolving canvas stream for targetVideoId: $targetVideoId (original: $videoId)")

      var videoUrl: String? = null
      // With no official video found, the song's own video is used only once YouTube says it is
      // a real video: an album track's "video" is its cover, still, and cropped to a square it
      // replaced the sharp cover with a zoomed, softer copy of itself.
      val needsVideoCheck = officialVideoId == null
      var isRealVideo = false
      var totalDurationSec: Long =
        if (targetVideoId == videoId) (durationSec?.takeIf { it > 0 } ?: 0L) else 0L

      // Try InnerTube direct clients (VISIONOS first as it serves complete files)
      val clients =
        listOf(
          YouTubeClient.VISIONOS,
          YouTubeClient.TVHTML5,
          YouTubeClient.ANDROID_VR_1_65_10,
          YouTubeClient.ANDROID_VR_1_43_32,
        )

      for (client in clients) {
        try {
          val response = YouTube.player(videoId = targetVideoId, client = client).getOrNull()
          if (needsVideoCheck) {
            val type = response?.videoDetails?.musicVideoType
            if (type == STATIC_ART_TYPE) {
              Timber.tag(TAG)
                .d("$targetVideoId is an album track: its video is its cover, no canvas")
              return@withContext null
            }
            if (type != null) isRealVideo = true
          }
          val streamingData = response?.streamingData ?: continue

          if (totalDurationSec <= 0L) {
            totalDurationSec = response.videoDetails?.lengthSeconds?.toLongOrNull() ?: 0L
          }

          val formats =
            (streamingData.formats.orEmpty() + streamingData.adaptiveFormats).filter { format ->
              val isVideo = format.width != null || format.mimeType.startsWith("video/")
              val hasUrl = !format.url.isNullOrBlank()
              isVideo && hasUrl
            }

          // Prioritize high quality: 1080p MP4, then 1080p, then 720p MP4, then 720p
          val candidate =
            formats
              .filter {
                it.mimeType.contains("mp4", ignoreCase = true) && (it.height ?: 0) in 1080..1440
              }
              .maxByOrNull { it.height ?: 0 }
              ?: formats.filter { (it.height ?: 0) in 1080..1440 }.maxByOrNull { it.height ?: 0 }
              ?: formats
                .filter {
                  it.mimeType.contains("mp4", ignoreCase = true) && (it.height ?: 0) in 720..1079
                }
                .maxByOrNull { it.height ?: 0 }
              ?: formats.filter { (it.height ?: 0) in 720..1079 }.maxByOrNull { it.height ?: 0 }
              ?: formats
                .filter { it.mimeType.contains("mp4", ignoreCase = true) }
                .maxByOrNull { it.height ?: 0 }
              ?: formats.maxByOrNull { it.height ?: 0 }

          if (candidate != null && !candidate.url.isNullOrBlank()) {
            videoUrl = candidate.url
            Timber.tag(TAG)
              .d(
                "Found high quality (${candidate.height}p) stream via InnerTube (${client.clientName}) for $targetVideoId: $videoUrl",
              )
            break
          }
        } catch (e: Exception) {
          Timber.tag(TAG)
            .w(e, "InnerTube client ${client.clientName} failed for targetVideoId: $targetVideoId")
        }
      }

      if (needsVideoCheck && !isRealVideo) {
        Timber.tag(TAG).d("Could not tell whether $targetVideoId is a real video: no canvas")
        return@withContext null
      }

      // Fall back to NewPipeExtractor if direct clients didn't yield a stream
      if (videoUrl.isNullOrBlank()) {
        try {
          val newPipeResult = NewPipeExtractor.getVideoUrlAndDuration(targetVideoId)
          if (newPipeResult != null) {
            videoUrl = newPipeResult.first
            if (totalDurationSec <= 0L) {
              totalDurationSec = newPipeResult.second
            }
            Timber.tag(TAG).d("Found video stream via NewPipe for $targetVideoId: $videoUrl")
          }
        } catch (e: Exception) {
          Timber.tag(TAG).w(e, "NewPipeExtractor failed for targetVideoId: $targetVideoId")
        }
      }

      // If official video failed to resolve, try original videoId as fallback
      if (videoUrl.isNullOrBlank() && targetVideoId != videoId) {
        try {
          val newPipeResult = NewPipeExtractor.getVideoUrlAndDuration(videoId)
          if (newPipeResult != null) {
            videoUrl = newPipeResult.first
            if (totalDurationSec <= 0L) {
              totalDurationSec = newPipeResult.second
            }
            Timber.tag(TAG).d("Found fallback video stream via NewPipe for $videoId: $videoUrl")
          }
        } catch (e: Exception) {
          Timber.tag(TAG).w(e, "Fallback NewPipeExtractor failed for videoId: $videoId")
        }
      }

      if (videoUrl.isNullOrBlank()) {
        Timber.tag(TAG).w("No video stream found for canvas targetVideoId: $targetVideoId")
        return@withContext null
      }

      // Calculate 5-second clip from the center of the video
      val totalDurationMs = if (totalDurationSec > 0) totalDurationSec * 1000L else 180_000L
      val clipDurationMs = 5_000L
      val centerMs = totalDurationMs / 2
      val startMs = (centerMs - clipDurationMs / 2).coerceAtLeast(0L)
      val endMs = (startMs + clipDurationMs).coerceAtMost(totalDurationMs)

      val artwork =
        CanvasArtwork(
          name = title,
          artist = artist,
          videoUrl = videoUrl,
          animated = videoUrl,
          clipStartMs = startMs,
          clipEndMs = endMs,
        )

      cache[videoId] = artwork
      if (targetVideoId != videoId) {
        cache[targetVideoId] = artwork
      }
      artwork
    }
  }
}
