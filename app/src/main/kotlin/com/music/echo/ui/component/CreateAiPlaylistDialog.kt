package echo.music.iad1tya.ui.component

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import echo.music.iad1tya.R
import echo.music.iad1tya.ai.weather.ManualAtmospherePreset
import echo.music.iad1tya.viewmodels.CreateAiPlaylistViewModel

@Composable
fun CreateAiPlaylistDialog(
  onDismiss: () -> Unit,
  onPlaylistCreated: (String) -> Unit,
  viewModel: CreateAiPlaylistViewModel = hiltViewModel(),
) {
  val context = LocalContext.current

  val prompt by viewModel.prompt.collectAsState()
  val numSongs by viewModel.numSongs.collectAsState()
  val manualAtmosphere by viewModel.manualAtmosphere.collectAsState()
  val isGenerating by viewModel.isGenerating.collectAsState()
  val generationLog by viewModel.generationLog.collectAsState()
  val errorLog by viewModel.errorLog.collectAsState()

  LaunchedEffect(Unit) { viewModel.resetState() }

  val handleDismiss = {
    viewModel.resetState()
    onDismiss()
  }

  Dialog(
    onDismissRequest = {
      if (!isGenerating) {
        handleDismiss()
      }
    },
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier = Modifier.fillMaxWidth(0.9f).wrapContentHeight(),
      shape = RoundedCornerShape(24.dp),
      color = MaterialTheme.colorScheme.surface,
      tonalElevation = 6.dp,
    ) {
      Column(
        modifier = Modifier.padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Text(
          text = "Create with AI",
          style = MaterialTheme.typography.headlineSmall,
          color = MaterialTheme.colorScheme.onSurface,
          fontWeight = FontWeight.Bold,
        )

        if (!isGenerating && errorLog == null) {
          // Prompt Input Field
          OutlinedTextField(
            value = prompt,
            onValueChange = viewModel::onPromptChanged,
            label = {
              Text(
                if (manualAtmosphere != null) "Extra vibes or specific artists (Optional)"
                else "What kind of playlist do you want?",
              )
            },
            placeholder = {
              Text(
                if (manualAtmosphere != null)
                  "${manualAtmosphere?.subtitle} — add extra artists or leave blank"
                else "e.g. upbeat workout pop or rainy evening acoustic",
              )
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = false,
            maxLines = 3,
            shape = RoundedCornerShape(12.dp),
          )

          // Optional Manual Atmosphere Presets (no location access required)
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text = "Optional atmosphere",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              FilterChip(
                selected = manualAtmosphere == null,
                onClick = { viewModel.onManualAtmosphereSelected(null) },
                label = { Text("Any") },
              )
              ManualAtmospherePreset.entries.forEach { preset ->
                FilterChip(
                  selected = manualAtmosphere == preset,
                  onClick = {
                    viewModel.onManualAtmosphereSelected(
                      if (manualAtmosphere == preset) null else preset,
                    )
                  },
                  label = { Text(preset.label.substringBefore(" ")) },
                )
              }
            }
          }

          // Song Count Slider
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = "Number of songs: ${numSongs.toInt()}",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Slider(
              value = numSongs,
              onValueChange = viewModel::onNumSongsChanged,
              valueRange = 5f..50f,
              steps = 44,
            )
          }

          // Action Buttons
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            OutlinedButton(
              onClick = { viewModel.generateFromTaste(onPlaylistCreated) },
              shape = RoundedCornerShape(12.dp),
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
              Text("From Taste", style = MaterialTheme.typography.labelLarge)
            }

            Row(
              horizontalArrangement = Arrangement.End,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              TextButton(onClick = handleDismiss) { Text(stringResource(R.string.cancel)) }
              Spacer(modifier = Modifier.width(8.dp))

              val canGenerate = prompt.isNotBlank() || manualAtmosphere != null

              Button(
                onClick = { viewModel.generatePlaylist(context, onPlaylistCreated) },
                enabled = canGenerate,
                shape = RoundedCornerShape(12.dp),
              ) {
                Text("Generate")
              }
            }
          }
        } else if (isGenerating) {
          Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            CircularProgressIndicator(
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.padding(top = 16.dp),
            )
            Text(
              text = generationLog,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
            )
          }
        } else if (errorLog != null) {
          Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            Text(
              text = errorLog!!,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.error,
              textAlign = TextAlign.Center,
            )
            Text(
              text = "Last Log: $generationLog",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
            )
            Button(onClick = viewModel::clearError) { Text(stringResource(R.string.try_again)) }
          }
        }
      }
    }
  }
}
