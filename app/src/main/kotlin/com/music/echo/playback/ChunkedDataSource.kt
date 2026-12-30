package com.music.echo.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import echo.music.iad1tya.utils.InnerTubeXResolver
import echo.music.iad1tya.utils.PlayerClient
import java.io.IOException
import java.io.InterruptedIOException

/**
 * Fetches a stream as a run of bounded ranges instead of one open-ended read.
 *
 * googlevideo paces a continuous response down to roughly playback speed: ask for a whole track in
 * one request and it arrives at about 15kB/s, barely ahead of the rate it is being consumed at. Ask
 * for the same bytes as bounded ranges and each one is served at line rate — measured on the same
 * track, over the same connection, seconds apart:
 * ```
 *   GET (unbounded)               15.5 kB/s
 *   Range: bytes=0-2097151         5.7 MB/s
 * ```
 *
 * That is the difference between a player that can build a buffer and one that can only just keep
 * up, and it is why a stall never recovers into a cushion: there is no spare bandwidth to catch up
 * with.
 *
 * [AudioCache] already fetches this way — it is why read-ahead can put a whole track on disk in the
 * time between songs. This puts the player's own reads on the same footing, which matters for the
 * track being listened to right now: read-ahead deliberately never touches it (Media3 locks a cache
 * entry to one writer), so without this it is the one track that always streams throttled.
 *
 * Transparent to everything above it.
 * [CacheDataSource][androidx.media3.datasource.cache.CacheDataSource] sees one continuous stream of
 * the length it asked for. Bounded requests are split too, so no caller can exceed
 * [PlayerClient.rangeBytesFor].
 */
@UnstableApi
class ChunkedDataSource(
  private val upstream: DataSource,
  private val chunkBytes: Long = DEFAULT_CHUNK_SIZE,
  private val refresher: StreamRefresher? = null,
) : DataSource {

  /** Supplies a fresh URL/headers for the same track when googlevideo answers 403/410 mid-song. */
  fun interface StreamRefresher {
    fun refresh(failedUri: Uri): Replacement?
  }

  data class Replacement(val uri: Uri, val headers: Map<String, String> = emptyMap())

  private var baseSpec: DataSpec? = null
  private var position = 0L
  private var bytesRemaining = 0L
  private var chunkRemaining = 0L
  private var chunkOpen = false
  private var rangeBytes = chunkBytes
  private var refreshesThisOpen = 0

  /** Set when the request can't be improved on, and is simply forwarded. */
  private var passthrough = false

  override fun addTransferListener(transferListener: TransferListener) {
    upstream.addTransferListener(transferListener)
  }

  /**
   * The total size has to be known up front, or there is no way to say where the last range ends.
   * Every progressive googlevideo URL carries it as `clen`, which costs nothing to read; anything
   * else is forwarded as-is.
   */
  override fun open(dataSpec: DataSpec): Long {
    baseSpec = dataSpec
    position = dataSpec.position
    refreshesThisOpen = 0

    val total = dataSpec.uri.getQueryParameter("clen")?.toLongOrNull()
    if (total == null) {
      passthrough = true
      chunkOpen = true
      try {
        return upstream.open(dataSpec)
      } catch (e: Exception) {
        if (e !is InterruptedIOException) {
          val who = dataSpec.uri.host ?: dataSpec.uri.toString().take(120)
          timber.log.Timber.w(TAG, "$who refused the stream: ${e.message}")
          report(dataSpec, e)
        }
        throw e
      }
    }

    passthrough = false
    val end =
      if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
        total
      } else {
        minOf(total, position + dataSpec.length)
      }
    bytesRemaining = (end - position).coerceAtLeast(0L)
    // Cap at 512 KB for googlevideo (matches InnerTubeX's ANDROID_VR/TVHTML5 limit).
    rangeBytes = minOf(chunkBytes, PlayerClient.rangeBytesFor(dataSpec.uri.toString()), DEFAULT_CHUNK_SIZE)
    if (bytesRemaining > 0) openChunk()
    return bytesRemaining
  }

  private fun openChunk() {
    val length = minOf(rangeBytes, bytesRemaining)
    var spec = requireNotNull(baseSpec).buildUpon().setPosition(position).setLength(length).build()
    var transientRetries = 0
    while (true) {
      try {
        upstream.open(spec)
        chunkRemaining = length
        chunkOpen = true
        return
      } catch (e: Exception) {
        if (e is InterruptedIOException) throw e
        val activeRefresher = refresher
        if (e is HttpDataSource.InvalidResponseCodeException &&
          (e.responseCode == 403 || e.responseCode == 410) &&
          activeRefresher != null &&
          refreshesThisOpen < MAX_REFRESHES_PER_OPEN
        ) {
          refreshesThisOpen++
          report(spec, e)
          val replacement = runCatching { activeRefresher.refresh(spec.uri) }.getOrNull()
          if (replacement != null) {
            val mergedHeaders = spec.httpRequestHeaders + replacement.headers
            spec =
              spec.buildUpon().setUri(replacement.uri).setHttpRequestHeaders(mergedHeaders).build()
            baseSpec =
              baseSpec?.buildUpon()?.setUri(replacement.uri)?.setHttpRequestHeaders(mergedHeaders)?.build()
            timber.log.Timber.tag(TAG).i(
              "Refreshed expired stream mid-song at byte $position (attempt $refreshesThisOpen)",
            )
            continue
          }
        }
        if (e !is HttpDataSource.InvalidResponseCodeException && position > 0L && transientRetries < 1) {
          transientRetries++
          continue
        }
        timber.log.Timber.w(
          TAG,
          "range $position-${position + length - 1} refused for " +
            "${spec.uri.getQueryParameter("c")}: ${e.message}",
        )
        report(spec, e)
        throw e
      }
    }
  }

  /**
   * Hands a refusal back to whoever minted the URL that was refused.
   *
   * [StreamResolver] sorts out whether the URL was one of its own — see
   * [InnerTubeXResolver.onRefused]. Anything that isn't a refusal, or isn't from a client it
   * models, costs nothing here.
   */
  private fun report(spec: DataSpec, e: Exception) {
    if (e is HttpDataSource.InvalidResponseCodeException) {
      InnerTubeXResolver.onRefused(spec.uri.toString())
    }
  }

  override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
    if (passthrough) return upstream.read(buffer, offset, length)
    if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT

    // A range that ends early is re-opened for the part that didn't
    // arrive, which is also how the step to the next range happens. The
    // attempt limit is what stops a server that has decided to send
    // nothing from spinning here forever.
    repeat(MAX_EMPTY_RANGES) {
      if (chunkRemaining == 0L) {
        closeChunk()
        openChunk()
      }
      val read = upstream.read(buffer, offset, minOf(length.toLong(), chunkRemaining).toInt())
      if (read != C.RESULT_END_OF_INPUT) {
        position += read
        chunkRemaining -= read
        bytesRemaining -= read
        return read
      }
      chunkRemaining = 0L
    }
    // Ranges kept coming back empty with bytes still owed: that is a truncated stream, not the
    // end of it. Reporting END_OF_INPUT here would let a cut-off download be saved as complete,
    // and made playback silently skip to the next song after the first range (~1 minute).
    // Retire the client that minted this URL too, so the refreshed URL comes from another one
    // instead of stalling at the same place again.
    baseSpec?.let { InnerTubeXResolver.onRefused(it.uri.toString()) }
    throw StreamTruncatedException(
      "Stream ended early: $bytesRemaining bytes missing after $MAX_EMPTY_RANGES empty ranges"
    )
  }

  /** The stream kept returning empty ranges while bytes were still owed. */
  class StreamTruncatedException(message: String) : IOException(message)

  private fun closeChunk() {
    if (chunkOpen) {
      upstream.close()
      chunkOpen = false
    }
  }

  override fun getUri(): Uri? = upstream.uri ?: baseSpec?.uri

  override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

  override fun close() {
    closeChunk()
    baseSpec = null
    bytesRemaining = 0L
    chunkRemaining = 0L
  }

  private companion object {
    const val TAG = "EchoMusic"
    const val DEFAULT_CHUNK_SIZE = 512 * 1024L
    const val MAX_REFRESHES_PER_OPEN = 2

    /** Enough to ride out a truncated range, not enough to hang on a dead one. */
    const val MAX_EMPTY_RANGES = 3
  }

  /** Wraps [upstream]'s sources so everything opened through it is ranged. */
  class Factory(
    private val upstream: DataSource.Factory,
    private val chunkBytes: Long = DEFAULT_CHUNK_SIZE,
    private val refresher: StreamRefresher? = null,
  ) : DataSource.Factory {
    override fun createDataSource(): DataSource =
      ChunkedDataSource(upstream.createDataSource(), chunkBytes, refresher)
  }
}
