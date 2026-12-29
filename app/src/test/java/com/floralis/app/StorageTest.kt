package com.floralis.app

import com.floralis.app.data.models.*
import com.floralis.app.data.repository.FloralisRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StorageTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var dir: File

    @Before fun setUp() { dir = tmp.newFolder("files") }

    private fun repo() = FloralisRepository(dir)

    @Test fun createUpdateDeleteAndRestartPersistence() = runBlocking {
        val r = repo(); r.load()
        assertNull(r.savePeriod(PeriodRecord("p1", "2026-01-01", "2026-01-05")))
        assertNull(r.savePeriod(PeriodRecord("p1", "2026-01-01", "2026-01-06", flow = "HEAVY"))) // update, no duplicate
        r.saveMood(MoodEntry("m1", "2026-01-02", "10:00", "😊", "Happy"))
        assertEquals(1, r.data.value.periods.size)
        // simulate app restart
        val r2 = repo(); r2.load()
        assertEquals("2026-01-06", r2.data.value.periods.single().end)
        assertEquals("HEAVY", r2.data.value.periods.single().flow)
        assertEquals(1, r2.data.value.moods.size)
        r2.deletePeriod("p1")
        val r3 = repo(); r3.load()
        assertTrue(r3.data.value.periods.isEmpty())
    }

    @Test fun overlappingAndInvalidPeriodsAreRejected() = runBlocking {
        val r = repo(); r.load()
        assertNull(r.savePeriod(PeriodRecord("a", "2026-01-01", "2026-01-05")))
        assertNotNull(r.savePeriod(PeriodRecord("b", "2026-01-04", "2026-01-08")))
        assertNotNull(r.savePeriod(PeriodRecord("c", "2026-02-10", "2026-02-01")))
        assertNotNull(r.savePeriod(PeriodRecord("d", "not-a-date")))
        assertEquals(1, r.data.value.periods.size)
    }

    @Test fun corruptedFileFallsBackToBackup() = runBlocking {
        val r = repo(); r.load()
        r.savePeriod(PeriodRecord("a", "2026-01-01", "2026-01-05"))
        r.savePeriod(PeriodRecord("b", "2026-02-01", "2026-02-05")) // creates .bak with first state
        File(dir, "data/periods.json").writeText("{ this is not json")
        val r2 = repo(); r2.load()
        assertEquals(1, r2.data.value.periods.size) // recovered from the last good backup copy
        assertTrue(File(dir, "data/periods.json.corrupt").exists()) // evidence preserved
    }

    @Test fun totallyCorruptedFilesYieldDefaultsNotCrash() = runBlocking {
        File(dir, "data").mkdirs()
        File(dir, "data/profile.json").writeText("garbage")
        File(dir, "data/periods.json").writeText("")
        val r = repo(); r.load()
        assertTrue(r.loaded.value)
        assertTrue(r.data.value.periods.isEmpty())
        assertFalse(r.data.value.profile.onboarded)
    }

    @Test fun writesAreAtomicNoTempFilesLeft() = runBlocking {
        val r = repo(); r.load()
        repeat(10) { r.saveMood(MoodEntry("m$it", "2026-01-01", "10:00", "😊", "Happy")) }
        assertTrue(File(dir, "data").listFiles()!!.none { it.name.endsWith(".tmp") })
        assertEquals(10, r.data.value.moods.size)
    }

    @Test fun unknownKeysFromNewerVersionsAreIgnored() = runBlocking {
        File(dir, "data").mkdirs()
        File(dir, "data/moods.json").writeText("""{"schema":5,"items":[{"id":"x","date":"2026-01-01","emoji":"😊","name":"Happy","future":true}],"extra":1}""")
        val r = repo(); r.load()
        assertEquals(1, r.data.value.moods.size)
    }

    @Test fun medicationLogReplacesSameDay() = runBlocking {
        val r = repo(); r.load()
        r.saveMedication(Medication("med", "Vit", startDate = "2026-01-01"))
        r.logMedication("med", "2026-01-02", "TAKEN", "08:00")
        r.logMedication("med", "2026-01-02", "SKIPPED", "09:00")
        assertEquals("SKIPPED", r.data.value.medicationLogs.single().status)
        r.deleteMedication("med")
        assertTrue(r.data.value.medicationLogs.isEmpty())
    }

    @Test fun deleteEverythingRemovesAllRecords() = runBlocking {
        val r = repo(); r.load()
        r.savePeriod(PeriodRecord("a", "2026-01-01"))
        r.saveWeight(WeightEntry("w", "2026-01-01", 60f))
        r.deleteEverything()
        assertTrue(r.data.value.periods.isEmpty()); assertTrue(r.data.value.weights.isEmpty())
        val r2 = repo(); r2.load()
        assertTrue(r2.data.value.periods.isEmpty()); assertTrue(r2.data.value.weights.isEmpty())
    }

    @Test fun weightIsOnePerDayAndValidated() = runBlocking {
        val r = repo(); r.load()
        assertNull(r.saveWeight(WeightEntry("a", "2026-03-01", 60f)))
        assertNull(r.saveWeight(WeightEntry("b", "2026-03-01", 61.5f))) // same day replaces
        assertNull(r.saveWeight(WeightEntry("c", "2026-04-01", 62f)))
        assertEquals(listOf(61.5f, 62f), r.data.value.weights.map { it.kg })
        assertNotNull(r.saveWeight(WeightEntry("d", "2026-05-01", 5f)))
        assertNotNull(r.saveWeight(WeightEntry("e", "2026-05-01", 900f)))
        assertNotNull(r.saveWeight(WeightEntry("f", "bad-date", 60f)))
        assertEquals(2, r.data.value.weights.size)
        val r2 = repo(); r2.load()
        assertEquals(2, r2.data.value.weights.size)
        r2.deleteWeight(r2.data.value.weights.first().id)
        assertEquals(1, r2.data.value.weights.size)
    }

    @Test fun oldFilesWithRemovedFeaturesStillLoad() = runBlocking {
        File(dir, "data").mkdirs()
        File(dir, "data/journal.json").writeText("""{"schema":1,"items":[{"id":"j","date":"2026-01-01"}]}""")
        File(dir, "data/settings.json").writeText("""{"schema":1,"data":{"theme":"MIDNIGHT","journalReminder":true}}""")
        val r = repo(); r.load()
        assertTrue(r.loaded.value)
        assertTrue(r.data.value.settings.weightReminder)
    }
}
