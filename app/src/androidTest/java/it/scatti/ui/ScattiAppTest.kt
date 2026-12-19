package it.scatti.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import it.scatti.AppActions
import it.scatti.AppState
import it.scatti.core.Phase
import it.scatti.core.SessionState
import it.scatti.core.Signal
import it.scatti.core.SprintResult
import it.scatti.core.WorkoutConfig
import it.scatti.core.WorkoutRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScattiAppTest {
    @get:Rule val compose = createComposeRule()

    private val fake = TestActions()

    @Test
    fun presetSoundAndStart() {
        fake.model = AppState(audioWarning = "Volume a zero")
        compose.setContent { ScattiApp(fake.model, fake) }
        compose.onNodeWithText("Volume a zero").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Prova bip").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText("I toni discendenti", substring = true).assertExists()
        compose.onNodeWithContentDescription("Nascondi legenda").performScrollTo().performClick()
        compose.onNodeWithText("Settimana 3").performScrollTo().performClick()
        compose.onNodeWithText("Settimana 3").assertIsSelected()
        compose.onNodeWithText("Avvia serie").performClick()
        compose.runOnIdle {
            assertEquals(1, fake.previews)
            assertEquals(WorkoutConfig(400, 5, 60), fake.requestedConfig)
        }
    }

    @Test
    fun validatesAndRestoresCustomSeries() {
        val restore = StateRestorationTester(compose)
        restore.setContent { ScattiApp(fake.model, fake) }
        compose.onNodeWithText("Personalizza").performScrollTo().performClick()
        val inputs = compose.onAllNodes(hasSetTextAction())
        for ((index, invalid) in listOf("9", "0", "901").withIndex()) {
            inputs[index].performTextReplacement(invalid)
            compose.onNodeWithText("Applica").assertIsNotEnabled()
            inputs[index].performTextReplacement(listOf("125", "4", "30")[index])
            compose.onNodeWithText("Applica").assertIsEnabled()
        }
        compose.onNodeWithText("Applica").performScrollTo().performClick()
        restore.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("125 m").assertExists()
        compose.onNodeWithText("Avvia serie").performClick()
        compose.runOnIdle { assertEquals(WorkoutConfig(125, 4, 30), fake.requestedConfig) }
    }

    @Test
    fun countdownDistanceAndRecoveryReferToTheRightSprint() {
        val session = SessionState(
            config = WorkoutConfig.presets.first(),
            phase = Phase.COUNTDOWN,
            signal = Signal.GOOD,
            secondsLeft = 10,
        )
        fake.model = AppState(session = session)
        compose.setContent { ScattiApp(fake.model, fake) }
        compose.onNodeWithText("10 s").assertExists()
        compose.onNodeWithText("Scatto 1 di 10").assertExists()
        compose.runOnIdle {
            fake.model = AppState(
                session = session.copy(
                    phase = Phase.SPRINT, distanceM = 55.8, sprintElapsedMs = 8_130,
                ),
            )
        }
        compose.onNodeWithText("55 m su 100 m").assertExists()
        compose.onNodeWithText("8,1 s").assertExists()
        compose.runOnIdle {
            fake.model = AppState(
                session = session.copy(
                    phase = Phase.RECOVERY, currentRep = 2, secondsLeft = 60,
                    results = listOf(SprintResult(1, 16_400, false, emptyList())),
                ),
            )
        }
        compose.onNodeWithText("Scatto 2 di 10").assertExists()
        compose.onNodeWithText("16,4 s").assertExists()
        compose.onNodeWithText("60 s").assertExists()
    }

    @Test
    fun showsGpsLossAndOnlyFinishesAfterConfirmation() {
        val paused = SessionState(
            config = WorkoutConfig.presets.first(),
            phase = Phase.PAUSED,
            signal = Signal.LOST,
            currentRep = 2,
            pausedForGps = true,
            results = listOf(SprintResult(1, 15_590, true, emptyList())),
        )
        fake.model = AppState(session = paused)
        compose.setContent { ScattiApp(fake.model, fake) }
        compose.onNodeWithText("GPS perso").assertExists()
        compose.onNodeWithText("15,6 s").assertExists()
        compose.onNodeWithText("Riprendi").performClick()
        compose.onNodeWithText("Pausa").performClick()
        compose.onNodeWithText("Termina serie").performClick()
        compose.onNodeWithText("Annulla").performClick()
        compose.runOnIdle { assertEquals(listOf("resume", "pause"), fake.calls) }
        compose.onNodeWithText("Termina serie").performClick()
        compose.onNodeWithText("Termina").performClick()
        compose.runOnIdle { assertEquals(listOf("resume", "pause", "finish"), fake.calls) }
    }

    @Test
    fun opensSummarySharesOnlyOnRequestAndConfirmsDeletion() {
        val record = WorkoutRecord(
            startedAtMs = 1_700_000_000_000,
            config = WorkoutConfig.presets.first(),
            results = listOf(
                SprintResult(1, 14_500, true, emptyList()),
                SprintResult(2, 16_000, false, emptyList()),
                SprintResult(3, 17_000, false, emptyList()),
            ),
        )
        fake.model = AppState(history = listOf(record), openResultId = record.startedAtMs)
        compose.setContent { ScattiApp(fake.model, fake) }
        compose.onNodeWithText("Riepilogo").assertIsDisplayed()
        compose.runOnIdle {
            assertNull(fake.model.openResultId)
            assertNull(fake.shared)
        }
        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToNode(hasText("16,5 s"))
        compose.onNodeWithText("16,5 s").assertIsDisplayed()
        list.performScrollToNode(hasText("Scatto 1"))
        compose.onNodeWithText("Scatto 1").performClick()
        compose.onNodeWithText("Mostra tutti gli scatti").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText("Condividi tempi").performClick()
        compose.runOnIdle { assertEquals(record, fake.shared) }
        compose.onNodeWithContentDescription("Indietro").performClick()
        compose.onNodeWithText("Storico").performClick()
        compose.onNodeWithText("Migliore · 16,0 s").performClick()
        list.performScrollToNode(hasText("Elimina serie"))
        compose.onNodeWithText("Elimina serie").performClick()
        compose.onNodeWithText("Annulla").performClick()
        compose.runOnIdle { assertEquals(listOf(record), fake.model.history) }
        compose.onNodeWithText("Elimina serie").performClick()
        compose.onNodeWithText("Elimina").performClick()
        compose.onNodeWithText("Ancora nessuna serie").assertExists()
    }

    private class TestActions : AppActions {
        var model by mutableStateOf(AppState())
        var requestedConfig: WorkoutConfig? = null
        var previews = 0
        var shared: WorkoutRecord? = null
        val calls = mutableListOf<String>()

        override fun start(config: WorkoutConfig) { requestedConfig = config }
        override fun testSound() { previews++ }
        override fun pause() { calls += "pause" }
        override fun resume() {
            calls += "resume"
            model = model.copy(session = model.session?.copy(phase = Phase.SEEKING, pausedForGps = false))
        }
        override fun finishSession() { calls += "finish" }
        override fun share(record: WorkoutRecord) { shared = record }
        override fun delete(record: WorkoutRecord) { model = model.copy(history = model.history - record) }
        override fun resultShown() { model = model.copy(openResultId = null) }
        override fun dismissError() { model = model.copy(error = null) }
    }
}
