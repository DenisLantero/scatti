package it.scatti.storage

import it.scatti.core.GeoPoint
import it.scatti.core.SprintResult
import it.scatti.core.WorkoutConfig
import it.scatti.core.WorkoutRecord
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class WorkoutArchiveTest {
    private val dir = Files.createTempDirectory("scatti-test").toFile()
    private val archive = WorkoutArchive(dir)
    private val path = listOf(GeoPoint(45.0, 12.0), GeoPoint(45.0, 12.00127))
    private val first = SprintResult(1, 16_345, weakGps = true, path)
    private val partial = WorkoutRecord(100, WorkoutConfig(100, 2, 60), listOf(first))

    @AfterTest
    fun cleanup() { dir.deleteRecursively() }

    @Test
    fun aCompletedRepSurvivesProcessRestartAndNextSaveReplacesOnlyItsOwnSeries() {
        archive.save(partial)
        val newProcess = WorkoutArchive(dir)
        assertEquals(listOf(partial), newProcess.load().records)
        val complete = partial.copy(results = listOf(first, first.copy(number = 2, weakGps = false)))
        newProcess.save(complete)
        newProcess.save(partial.copy(startedAtMs = 200))
        assertEquals(listOf(200L, 100L), archive.load().records.map { it.startedAtMs })
        val last = archive.load().records.last()
        assertEquals(complete, last)
        assertTrue(last.complete)
        assertEquals(2, last.reliable.single().number)
    }

    @Test
    fun interruptedWriteDoesNotReplacePreviousRepAndDamagedSeriesDoesNotHideOthers() {
        archive.save(partial)
        File(dir, "100.json.pending").writeText("{")
        File(dir, "150.json").writeText("broken")
        File(dir, "200.json").writeText("""{"version":45}""")
        assertEquals(WorkoutArchive.History(listOf(partial), 2), archive.load())
    }

    @Test
    fun deletionOnlyRemovesTheSelectedSession() {
        archive.save(partial)
        archive.save(partial.copy(startedAtMs = 200))
        archive.delete(200)
        archive.delete(200)
        assertEquals(listOf(partial), archive.load().records)
    }

    @Test
    fun noRecordForAnAbortedFirstAttempt() {
        assertFailsWith<IllegalArgumentException> { archive.save(partial.copy(results = emptyList())) }
        assertTrue(archive.load().records.isEmpty())
    }
}
