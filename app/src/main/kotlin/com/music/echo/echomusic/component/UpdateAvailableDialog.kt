package echo.music.iad1tya.echomusic.component

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Observer
import androidx.work.WorkInfo
import androidx.work.WorkManager
import echo.music.iad1tya.R
import echo.music.iad1tya.echomusic.updater.ChangelogSection
import echo.music.iad1tya.echomusic.updater.UPDATE_WEBSITE_URL
import echo.music.iad1tya.echomusic.updater.enqueueUpdateDownload
import echo.music.iad1tya.echomusic.updater.launchApkInstaller
import echo.music.iad1tya.ui.utils.parseMarkdownToSections
import echo.music.iad1tya.ui.utils.parseSimpleMarkdown
import echo.music.iad1tya.ui.utils.safeOpenUri
import java.io.File
import racra.compose.smooth_corner_rect_library.AbsoluteSmoothCornerShape

/**
 * Displays a dialog informing the user that a newer version of the application is available, with
 * direct in-app APK download/install (when [apkUrl] is present) plus a website fallback link.
 *
 * @param version The latest version tag or display string.
 * @param changelog Pre-parsed structured changelog sections, if available.
 * @param description Raw release description or fallback Markdown text.
 * @param apkUrl Direct APK download URL for the matching ABI, if available.
 * @param fileSize Human-readable download size (e.g. "40.6 MB").
 * @param releaseUrl Website fallback URL when user taps Website or when [apkUrl] is missing.
 * @param onDismiss Invoked when the user dismisses the dialog.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun UpdateAvailableDialog(
  version: String,
  changelog: List<ChangelogSection>,
  description: String?,
  apkUrl: String? = null,
  fileSize: String = "",
  releaseUrl: String = UPDATE_WEBSITE_URL,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  var isDownloading by remember { mutableStateOf(false) }
  var downloadProgress by remember { mutableFloatStateOf(0f) }
  var downloadedFile by remember { mutableStateOf<File?>(null) }

  DisposableEffect(context) {
    val liveData = WorkManager.getInstance(context).getWorkInfosForUniqueWorkLiveData("update_download")
    val observer =
      Observer<List<WorkInfo>> { workInfos ->
        val workInfo = workInfos?.firstOrNull() ?: return@Observer
        when (workInfo.state) {
          WorkInfo.State.ENQUEUED,
          WorkInfo.State.RUNNING -> {
            isDownloading = true
            downloadProgress = workInfo.progress.getFloat("progress", 0f)
          }
          WorkInfo.State.SUCCEEDED -> {
            isDownloading = false
            downloadProgress = 1f
            downloadedFile = workInfo.outputData.getString("file_path")?.let(::File)?.takeIf { it.exists() }
          }
          WorkInfo.State.FAILED,
          WorkInfo.State.CANCELLED -> {
            isDownloading = false
            downloadProgress = 0f
          }
          else -> Unit
        }
      }
    liveData.observeForever(observer)
    onDispose { liveData.removeObserver(observer) }
  }

  val isDownloadComplete = downloadedFile?.exists() == true
  val cardShape =
    AbsoluteSmoothCornerShape(
      cornerRadiusTL = 30.dp,
      cornerRadiusTR = 30.dp,
      cornerRadiusBL = 30.dp,
      cornerRadiusBR = 30.dp,
      smoothnessAsPercentTL = 60,
      smoothnessAsPercentTR = 60,
      smoothnessAsPercentBL = 60,
      smoothnessAsPercentBR = 60,
    )
  val blockShape = AbsoluteSmoothCornerShape(22.dp, 60)
  val actionShape = AbsoluteSmoothCornerShape(18.dp, 60)

  BasicAlertDialog(onDismissRequest = onDismiss) {
    Surface(
      modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
      shape = cardShape,
      color = MaterialTheme.colorScheme.surfaceContainerHigh,
      tonalElevation = 8.dp,
    ) {
      Column(
        modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        Surface(
          shape = blockShape,
          color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
          Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Surface(
                shape = AbsoluteSmoothCornerShape(12.dp, 60),
                color = MaterialTheme.colorScheme.primaryContainer,
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Icon(
                    painter = painterResource(R.drawable.update),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(16.dp),
                  )
                  Text(
                    text = stringResource(R.string.update_available_title),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                  )
                }
              }
            }

            Text(
              text = "Version $version is available",
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
            )
            if (fileSize.isNotBlank()) {
              Text(
                text = "Download size: $fileSize",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }

        if (changelog.isNotEmpty() || !description.isNullOrEmpty()) {
          Surface(
            modifier = Modifier.weight(1f, fill = false),
            shape = blockShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
          ) {
            Column(
              modifier =
                Modifier.fillMaxWidth().padding(14.dp).verticalScroll(rememberScrollState()),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = stringResource(R.string.changelog),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
              )

              val (effectiveDescription, effectiveSections) =
                remember(changelog, description) {
                  if (changelog.isNotEmpty()) {
                    Pair(description?.takeIf { it.isNotBlank() }, changelog)
                  } else if (!description.isNullOrBlank()) {
                    parseMarkdownToSections(description)
                  } else {
                    Pair(null, emptyList())
                  }
                }

              if (!effectiveDescription.isNullOrBlank()) {
                Text(
                  text =
                    parseSimpleMarkdown(effectiveDescription, MaterialTheme.colorScheme.primary),
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(bottom = 4.dp),
                )
              }

              if (effectiveSections.isNotEmpty()) {
                effectiveSections.forEach { section ->
                  if (section.title.isNotBlank()) {
                    Text(
                      text = section.title,
                      style = MaterialTheme.typography.titleSmall,
                      fontWeight = FontWeight.Bold,
                      color = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.padding(top = 6.dp),
                    )
                  }
                  section.items.forEach { item ->
                    Row(
                      modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                      Text(
                        text = "•",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                      )
                      Text(
                        text = parseSimpleMarkdown(item.trim(), MaterialTheme.colorScheme.primary),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                      )
                    }
                  }
                }
              }
            }
          }
        }

        if (isDownloading) {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (downloadProgress > 0f) {
              LinearProgressIndicator(
                progress = { downloadProgress },
                modifier =
                  Modifier.fillMaxWidth()
                    .height(6.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(3.dp)),
              )
            } else {
              LinearProgressIndicator(
                modifier =
                  Modifier.fillMaxWidth()
                    .height(6.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(3.dp)),
              )
            }
            Text(
              text =
                if (downloadProgress > 0f) "Downloading update… ${(downloadProgress * 100).toInt()}%"
                else "Starting download…",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          TextButton(
            onClick = onDismiss,
            shape = actionShape,
          ) {
            Text(text = if (isDownloading) "Hide" else "Later", maxLines = 1)
          }
          TextButton(
            onClick = {
              onDismiss()
              context.safeOpenUri(releaseUrl)
            },
            shape = actionShape,
          ) {
            Text(text = "Website", maxLines = 1)
          }
          Button(
            onClick = {
              if (isDownloadComplete) {
                downloadedFile?.let { launchApkInstaller(context, it) }
              } else if (!apkUrl.isNullOrBlank()) {
                enqueueUpdateDownload(context, apkUrl, version, fileSize)
                isDownloading = true
              } else {
                onDismiss()
                context.safeOpenUri(releaseUrl)
              }
            },
            enabled = !isDownloading || isDownloadComplete,
            shape = actionShape,
          ) {
            Text(
              text =
                when {
                  isDownloadComplete -> "Install"
                  isDownloading -> "${(downloadProgress * 100).toInt()}%"
                  else -> "Download"
                },
              maxLines = 1,
            )
          }
        }
      }
    }
  }
}
