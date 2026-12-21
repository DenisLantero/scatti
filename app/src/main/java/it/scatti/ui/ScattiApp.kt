package it.scatti.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import it.scatti.AppActions
import it.scatti.AppState
import it.scatti.core.WorkoutConfig

private enum class Page { Training, Customize, History }

private val ConfigSaver = listSaver<WorkoutConfig, Int>(
    save = { listOf(it.distanceM, it.repetitions, it.recoverySec) },
    restore = { WorkoutConfig(it[0], it[1], it[2]) },
)

@Composable
fun ScattiApp(state: AppState, actions: AppActions) {
    var page by rememberSaveable { mutableStateOf(Page.Training) }
    var selectedConfig by rememberSaveable(stateSaver = ConfigSaver) {
        mutableStateOf(state.initialConfig)
    }
    var resultId by rememberSaveable { mutableStateOf<Long?>(null) }
    val historyState = rememberSaveableStateHolder()
    val session = state.session
    val record = (state.openResultId ?: resultId)?.let { id ->
        state.history.find { it.startedAtMs == id }
    }

    LaunchedEffect(state.openResultId, record?.startedAtMs, session == null) {
        if (state.openResultId != null && record != null && session == null) {
            page = Page.Training
            resultId = record.startedAtMs
            actions.resultShown()
        }
    }

    val goBack = {
        when {
            state.preview != null -> actions.closeMap()
            resultId != null -> resultId = null
            else -> page = Page.Training
        }
    }
    BackHandler(
        enabled = session == null && (state.preview != null || resultId != null || page != Page.Training),
        onBack = goBack,
    )

    MaterialTheme(colorScheme = ScattiColors) {
        Surface(modifier = Modifier.fillMaxSize(), color = Paper, contentColor = Ink) {
            Box(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Box(Modifier.widthIn(max = 620.dp).fillMaxSize()) {
                    when {
                        session != null -> SessionScreen(state, actions)
                        state.preview != null -> PreviewScreen(state, actions)
                        record != null -> ResultsScreen(
                            record = record,
                            onBack = goBack,
                            onShare = { actions.share(record) },
                            onShareImage = { actions.shareImage(record) },
                            onDelete = {
                                resultId = null
                                actions.delete(record)
                            },
                        )
                        page == Page.History -> historyState.SaveableStateProvider("history") {
                            HistoryScreen(
                                records = state.history,
                                onOpen = { resultId = it.startedAtMs },
                                onBack = goBack,
                            )
                        }
                        page == Page.Customize -> CustomizeScreen(
                            config = selectedConfig,
                            onBack = goBack,
                            onApply = {
                                selectedConfig = it
                                page = Page.Training
                            },
                        )
                        else -> TrainingScreen(
                            config = selectedConfig,
                            audioWarning = state.audioWarning,
                            onSelect = { selectedConfig = it },
                            onEdit = { page = Page.Customize },
                            onHistory = { page = Page.History },
                            onPlay = actions::testSound,
                            onMap = { actions.openMap(selectedConfig) },
                            onStart = { actions.start(selectedConfig) },
                        )
                    }
                }
            }
        }

        if (state.sharingImage) {
            AlertDialog(
                onDismissRequest = actions::cancelShareImage,
                title = { Text("Preparo l’immagine") },
                text = { LinearProgressIndicator() },
                confirmButton = {
                    TextButton(onClick = actions::cancelShareImage) { Text("Annulla") }
                },
            )
        } else if (state.error != null) {
            AlertDialog(
                onDismissRequest = actions::dismissError,
                title = { Text("Attenzione") },
                text = { Text(state.error, Modifier.verticalScroll(rememberScrollState())) },
                confirmButton = {
                    TextButton(onClick = actions::dismissError) { Text("Chiudi") }
                },
            )
        }
    }
}
