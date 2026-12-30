package com.music.shazamkit

import com.music.shazamkit.models.RecognitionResult
import com.music.shazamkit.models.ShazamRequestJson
import com.music.shazamkit.models.ShazamResponseJson
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

/** Shazam music recognition with built-in rate limiting and queue management */
object Shazam {

  private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

  // Configuration
  private const val MAX_CONCURRENT_REQUESTS = 2

  private const val MIN_REQUEST_INTERVAL_MS = 1000L

  private const val MAX_RETRIES = 3

  private const val INITIAL_RETRY_DELAY_MS = 2000L

  private const val CACHE_DURATION_MS = 300000L

  private const val MAX_QUEUE_SIZE = 50

  // Internal State
  private val activeRequests = AtomicInteger(0)

  private var lastRequestTime = 0L

  private val requestMutex = Mutex()

  private val requestQueue = ConcurrentLinkedQueue<PendingRequest>()

  private val resultCache = ConcurrentHashMap<String, CachedResult>()

  private var nextRequestId = 0L

  private var isProcessingQueue = false

  // HTTP Client Configuration
  private val client by lazy {
    HttpClient(OkHttp) {
      engine {
        config {
          connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
          readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
          callTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
        }
      }
      install(ContentNegotiation) {
        json(
          Json {
            isLenient = true
            ignoreUnknownKeys = true
            encodeDefaults = true
          },
        )
      }
      expectSuccess = false
    }
  }

  private val userAgents =
    listOf(
      "Dalvik/2.1.0 (Linux; U; Android 14; Pixel 8 Build/AP1A.240505.005)",
      "Dalvik/2.1.0 (Linux; U; Android 13; SM-S918B Build/TP1A.220624.014)",
      "Dalvik/2.1.0 (Linux; U; Android 14; OnePlus 12 Build/UKQ1.230924.001)",
      "Dalvik/2.1.0 (Linux; U; Android 12; Pixel 6 Build/SD1A.210817.036)",
      "Dalvik/2.1.0 (Linux; U; Android 13; Xiaomi 13 Build/TKQ1.220905.001)",
    )

  private val timezones =
    listOf(
      "Europe/Paris",
      "Europe/London",
      "America/New_York",
      "America/Los_Angeles",
      "Asia/Tokyo",
      "Asia/Dubai",
    )

  /**
   * Recognize music from audio signature
   *
   * @param signature Audio signature in Shazam DejaVu format
   * @param sampleDurationMs Sample duration in milliseconds
   * @return Result containing recognition result or error
   */
  suspend fun recognize(signature: String, sampleDurationMs: Long): Result<RecognitionResult> {
    val cacheKey = generateCacheKey(signature)
    getCachedResult(cacheKey)?.let {
      return Result.success(it)
    }

    return enqueueRequest(signature, sampleDurationMs)
  }

  /** Get number of pending requests in queue */
  fun getPendingRequestsCount(): Int = requestQueue.size

  /** Get number of active requests */
  fun getActiveRequestsCount(): Int = activeRequests.get()

  /** Clear cache */
  fun clearCache() {
    resultCache.clear()
  }

  /** Cancel all pending requests */
  fun cancelPendingRequests() {
    requestQueue.clear()
  }

  /** Cleanup resources */
  fun cleanup() {
    cancelPendingRequests()
    clearCache()
    client.close()
  }

  /** Enqueue request for processing */
  private suspend fun enqueueRequest(
    signature: String,
    sampleDurationMs: Long,
  ): Result<RecognitionResult> {
    val request = requestMutex.withLock {
      if (requestQueue.size >= MAX_QUEUE_SIZE) {
        return Result.failure(Exception("Request queue is full. Please wait."))
      }

      val requestId = nextRequestId++
      val request =
        PendingRequest(id = requestId, signature = signature, sampleDurationMs = sampleDurationMs)

      requestQueue.offer(request)

      if (!isProcessingQueue) {
        isProcessingQueue = true
        scope.launch { processQueue() }
      }

      request
    }

    return request.awaitResult()
  }

  /** Process request queue */
  private suspend fun processQueue() {
    while (true) {
      val request =
        requestMutex.withLock {
          requestQueue.poll() ?: run {
            isProcessingQueue = false
            return
          }
        }

      while (activeRequests.get() >= MAX_CONCURRENT_REQUESTS) {
        delay(50)
      }

      activeRequests.incrementAndGet()

      scope.launch {
        try {
          val result = executeRequest(request.signature, request.sampleDurationMs)
          request.completeWith(result)
        } catch (e: Exception) {
          request.completeWith(Result.failure(e))
        } finally {
          activeRequests.decrementAndGet()
        }
      }

      enforceRateLimit()
    }
  }

  /** Execute recognition request with retry logic */
  private suspend fun executeRequest(
    signature: String,
    sampleDurationMs: Long,
  ): Result<RecognitionResult> {
    var lastException: Exception? = null

    for (attempt in 0 until MAX_RETRIES) {
      try {
        enforceRateLimit()

        val result = performRecognition(signature, sampleDurationMs)

        val cacheKey = generateCacheKey(signature)
        cacheResult(cacheKey, result)

        return Result.success(result)
      } catch (e: Exception) {
        lastException = e
        val msg = e.message.orEmpty()
        val retryable =
          e is java.io.IOException ||
            msg.contains("429") ||
            msg.contains("Too many requests", ignoreCase = true) ||
            msg.contains("temporarily unavailable", ignoreCase = true)

        if (retryable && attempt < MAX_RETRIES - 1) {
          delay(calculateBackoffDelay(attempt))
          continue
        }
        throw e
      }
    }

    throw lastException ?: Exception("Recognition failed after $MAX_RETRIES attempts")
  }

  /** Perform actual recognition request */
  private suspend fun performRecognition(
    signature: String,
    sampleDurationMs: Long,
  ): RecognitionResult {
    // Shazam Discovery v5 expects Unix epoch timestamps in milliseconds (matches SongRec/ShazamIO).
    val timestamp = System.currentTimeMillis()
    val uuid1 = UUID.randomUUID().toString().uppercase()
    val uuid2 = UUID.randomUUID().toString()

    val request =
      ShazamRequestJson(
        geolocation =
          ShazamRequestJson.Geolocation(
            altitude = Random.nextDouble() * 400 + 100,
            latitude = Random.nextDouble() * 180 - 90,
            longitude = Random.nextDouble() * 360 - 180,
          ),
        signature =
          ShazamRequestJson.Signature(
            samplems = sampleDurationMs,
            timestamp = timestamp,
            uri = signature,
          ),
        timestamp = timestamp,
        timezone = timezones.random(),
      )

    val response =
      client.post("https://amp.shazam.com/discovery/v5/en/US/android/-/tag/$uuid1/$uuid2") {
        parameter("sync", "true")
        parameter("webv3", "true")
        parameter("sampling", "true")
        parameter("connected", "")
        parameter("shazamapiversion", "v3")
        parameter("sharehub", "true")
        parameter("video", "v3")
        header("User-Agent", userAgents.random())
        header("Content-Language", "en_US")
        contentType(ContentType.Application.Json)
        setBody(request)
      }

    if (!response.status.isSuccess()) {
      val statusCode = response.status.value
      when (statusCode) {
        429 -> throw Exception("Too many requests")
        404 -> throw Exception("No match found")
        in 500..599 -> throw Exception("Shazam service temporarily unavailable")
        else -> throw Exception("Recognition failed (error $statusCode)")
      }
    }

    val shazamResponse = response.body<ShazamResponseJson>()
    return shazamResponse.toRecognitionResult() ?: throw Exception("No match found")
  }

  /** Enforce minimum time between requests */
  private suspend fun enforceRateLimit() {
    val currentTime = System.currentTimeMillis()
    val timeSinceLastRequest = currentTime - lastRequestTime

    if (timeSinceLastRequest < MIN_REQUEST_INTERVAL_MS) {
      val delayTime = MIN_REQUEST_INTERVAL_MS - timeSinceLastRequest
      delay(delayTime)
    }

    lastRequestTime = System.currentTimeMillis()
  }

  /** Calculate delay using Exponential Backoff */
  private fun calculateBackoffDelay(attempt: Int): Long {
    return INITIAL_RETRY_DELAY_MS * (1 shl attempt)
  }

  /** Generate cache key */
  private fun generateCacheKey(signature: String): String {
    return signature.hashCode().toString()
  }

  /** Get result from cache */
  private fun getCachedResult(key: String): RecognitionResult? {
    val cached = resultCache[key] ?: return null
    val currentTime = System.currentTimeMillis()

    if (currentTime - cached.timestamp > CACHE_DURATION_MS) {
      resultCache.remove(key)
      return null
    }

    return cached.result
  }

  /** Cache result */
  private fun cacheResult(key: String, result: RecognitionResult) {
    resultCache[key] = CachedResult(timestamp = System.currentTimeMillis(), result = result)

    cleanupCache()
  }

  /** Cleanup expired cache entries */
  private fun cleanupCache() {
    if (resultCache.size < 100) return

    val currentTime = System.currentTimeMillis()
    val iterator = resultCache.entries.iterator()

    while (iterator.hasNext()) {
      val entry = iterator.next()
      if (currentTime - entry.value.timestamp > CACHE_DURATION_MS) {
        iterator.remove()
      }
    }
  }

  /** Convert Shazam response to internal model */
  private fun ShazamResponseJson.toRecognitionResult(): RecognitionResult? {
    val track = this.track ?: return null

    val songSection = track.sections?.find { it?.type == "SONG" }
    val metadata = songSection?.metadata
    val album = metadata?.find { it?.title == "Album" }?.text
    val label = metadata?.find { it?.title == "Label" }?.text
    val releaseDate = metadata?.find { it?.title == "Released" }?.text

    val lyricsSection = track.sections?.find { it?.type == "LYRICS" }
    val lyrics = lyricsSection?.text

    val appleAction =
      track.hub
        ?.options
        ?.firstOrNull { it?.providername?.contains("apple", ignoreCase = true) == true }
        ?.actions
        ?.firstOrNull()

    val spotifyProvider =
      track.hub?.providers?.find { it?.caption?.contains("spotify", ignoreCase = true) == true }

    val youtubeAction =
      track.hub
        ?.options
        ?.find { it?.type?.contains("video", ignoreCase = true) == true }
        ?.actions
        ?.firstOrNull()

    val youtubeVideoId =
      youtubeAction?.uri?.let { uri ->
        uri.substringAfterLast("v=", "").takeIf { it.isNotEmpty() }
          ?: uri.substringAfterLast("/", "").takeIf { it.isNotEmpty() && it.length == 11 }
      }

    return RecognitionResult(
      trackId = track.key ?: tagid ?: "",
      title = track.title ?: "",
      artist = track.subtitle ?: "",
      album = album,
      coverArtUrl = track.images?.coverart,
      coverArtHqUrl = track.images?.coverarthq,
      genre = track.genres?.primary,
      releaseDate = releaseDate,
      label = label,
      lyrics = lyrics,
      shazamUrl = track.url,
      appleMusicUrl = appleAction?.uri,
      spotifyUrl = spotifyProvider?.actions?.firstOrNull()?.uri,
      isrc = track.isrc,
      youtubeVideoId = youtubeVideoId,
    )
  }

  /** Pending request in queue */
  private class PendingRequest(val id: Long, val signature: String, val sampleDurationMs: Long) {
    private val deferred = CompletableDeferred<Result<RecognitionResult>>()

    suspend fun awaitResult(): Result<RecognitionResult> = deferred.await()

    fun completeWith(result: Result<RecognitionResult>) {
      deferred.complete(result)
    }
  }

  /** Cached result */
  private data class CachedResult(val timestamp: Long, val result: RecognitionResult)
}
