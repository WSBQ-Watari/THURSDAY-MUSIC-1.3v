package echo.music.iad1tya.echomusic.updater.downloadmanager

import android.content.Context
import android.os.Environment
import echo.music.iad1tya.R
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.*

class CustomDownloadManager {
  private var downloadJob: Job? = null
  private var isPaused = false

  fun downloadApk(
    context: Context,
    apkUrl: String,
    onProgress: (Float) -> Unit,
    onDownloadComplete: (File) -> Unit,
    onError: (String) -> Unit,
  ) {
    downloadJob?.cancel()
    isPaused = false

    downloadJob =
      CoroutineScope(Dispatchers.IO).launch {
        var connection: HttpURLConnection? = null
        try {
          var currentUrl = URL(apkUrl)
          var activeConnection: HttpURLConnection? = null
          for (hop in 0..5) {
            if (!currentUrl.protocol.equals("https", ignoreCase = true)) {
              withContext(Dispatchers.Main) { onError("Only HTTPS download URLs are allowed") }
              return@launch
            }
            val conn =
              (currentUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15000
                readTimeout = 15000
                instanceFollowRedirects = false
              }
            conn.connect()
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_OK) {
              activeConnection = conn
              break
            }
            if (code in 300..399) {
              val location = conn.getHeaderField("Location")
              conn.disconnect()
              if (location.isNullOrBlank()) {
                withContext(Dispatchers.Main) { onError("Invalid redirect URL") }
                return@launch
              }
              currentUrl = URL(currentUrl, location)
              continue
            }
            conn.disconnect()
            withContext(Dispatchers.Main) { onError("Server returned HTTP $code") }
            return@launch
          }
          if (activeConnection == null) {
            withContext(Dispatchers.Main) { onError("Too many redirects") }
            return@launch
          }
          connection = activeConnection

          val fileLength = activeConnection.contentLength
          val downloadDir =
            File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "echo_updates")
          if (!downloadDir.exists()) {
            downloadDir.mkdirs()
          }

          val outputFile = File(downloadDir, "echomusic.apk")
          activeConnection.inputStream.use { inputStream ->
            FileOutputStream(outputFile).use { outputStream ->
              val buffer = ByteArray(8192)
              var bytesRead: Int
              var totalBytesRead = 0L

              while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                if (isPaused || !isActive) {
                  return@launch
                }

                outputStream.write(buffer, 0, bytesRead)
                totalBytesRead += bytesRead

                if (fileLength > 0) {
                  val progress = totalBytesRead.toFloat() / fileLength.toFloat()
                  withContext(Dispatchers.Main) { onProgress(progress) }
                }
              }

              outputStream.flush()
            }
          }

          withContext(Dispatchers.Main) { onDownloadComplete(outputFile) }
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          withContext(Dispatchers.Main) {
            onError(e.message ?: context.getString(R.string.download_failed))
          }
        } finally {
          connection?.disconnect()
        }
      }
  }

  fun pauseDownload() {
    isPaused = true
    downloadJob?.cancel()
  }

  fun cancelDownload() {
    downloadJob?.cancel()
    downloadJob = null
  }
}
