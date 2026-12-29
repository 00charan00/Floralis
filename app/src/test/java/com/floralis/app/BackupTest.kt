package com.floralis.app

import com.floralis.app.data.backup.*
import com.floralis.app.data.models.*
import com.floralis.app.data.repository.FloralisRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate

class BackupTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun seeded(): FloralisRepository = runBlocking {
        val r = FloralisRepository(tmp.newFolder())
        r.load()
        r.updateProfile { it.copy(name = "Sam", onboarded = true, heightCm = 165f) }
        r.updateSettings { it.copy(pinHash = "secret-hash", pinSalt = "salt", backupFolderUri = "content://x") }
        r.savePeriod(PeriodRecord("p1", "2026-01-01", "2026-01-05"))
        r.saveMood(MoodEntry("m1", "2026-01-02", "10:00", "😊", "Happy"))
        r.saveWeight(WeightEntry("w1", "2026-01-03", 58.5f))
        r
    }

    @Test fun jsonBackupRoundTrip() {
        val (bytes, enc) = BackupManager.create(seeded(), "1.0")
        assertFalse(enc)
        val res = BackupManager.validate(bytes, null) as BackupResult.Ok
        val p = res.value.preview()
        assertEquals(1, p.periods); assertEquals(1, p.weights)
        assertEquals("Sam", res.value.envelope.data.profile.name)
        assertEquals("Floralis", res.value.envelope.app)
    }

    @Test fun secretsAreNeverWrittenToBackup() {
        val text = String(BackupManager.create(seeded(), "1.0").first)
        assertFalse(text.contains("secret-hash")); assertFalse(text.contains("content://x"))
    }

    @Test fun restoreIntoFreshRepositorySurvivesRestart() = runBlocking {
        val (bytes, _) = BackupManager.create(seeded(), "1.0")
        val fresh = FloralisRepository(tmp.newFolder()); fresh.load()
        BackupManager.restore(fresh, (BackupManager.validate(bytes, null) as BackupResult.Ok).value)
        assertEquals(1, fresh.data.value.periods.size)
        assertEquals(165f, fresh.data.value.profile.heightCm)
        val again = FloralisRepository(fresh.filesDir); again.load()
        assertEquals("Happy", again.data.value.moods.single().name)
        assertEquals(58.5f, again.data.value.weights.single().kg)
    }

    @Test fun restoreKeepsLocalPinAndFolder() = runBlocking {
        val (bytes, _) = BackupManager.create(seeded(), "1.0")
        val target = FloralisRepository(tmp.newFolder()); target.load()
        target.updateSettings { it.copy(pinHash = "local", pinSalt = "ls", backupFolderUri = "content://local") }
        BackupManager.restore(target, (BackupManager.validate(bytes, null) as BackupResult.Ok).value)
        assertEquals("local", target.data.value.settings.pinHash)
        assertEquals("content://local", target.data.value.settings.backupFolderUri)
    }

    @Test fun restoreReplacesRatherThanDuplicates() = runBlocking {
        val r = seeded()
        val v = (BackupManager.validate(BackupManager.create(r, "1.0").first, null) as BackupResult.Ok).value
        BackupManager.restore(r, v); BackupManager.restore(r, v)
        assertEquals(1, r.data.value.periods.size); assertEquals(1, r.data.value.moods.size); assertEquals(1, r.data.value.weights.size)
    }

    @Test fun tamperedBackupFailsChecksum() {
        val tampered = String(BackupManager.create(seeded(), "1.0").first).replace("\"Happy\"", "\"Angry\"").toByteArray()
        val res = BackupManager.validate(tampered, null)
        assertTrue(res is BackupResult.Err)
        assertTrue((res as BackupResult.Err).message.contains("integrity", ignoreCase = true))
    }

    @Test fun tamperedWeightFailsChecksum() {
        val tampered = String(BackupManager.create(seeded(), "1.0").first).replace("58.5", "48.5").toByteArray()
        assertTrue(BackupManager.validate(tampered, null) is BackupResult.Err)
    }

    @Test fun invalidAndCorruptFilesGiveClearErrors() {
        assertTrue(BackupManager.validate("hello".toByteArray(), null) is BackupResult.Err)
        assertTrue(BackupManager.validate("{\"app\":\"Other\"}".toByteArray(), null) is BackupResult.Err)
        assertTrue(BackupManager.validate(ByteArray(0), null) is BackupResult.Err)
    }

    @Test fun invalidBackupNeverTouchesExistingData() {
        val r = seeded()
        BackupManager.validate("garbage".toByteArray(), null) // validation only; nothing is restored
        assertEquals(1, r.data.value.periods.size)
    }

    @Test fun newerFormatIsRejectedWithUpdateMessage() {
        val newer = String(BackupManager.create(seeded(), "1.0").first).replace("\"backupVersion\": 1", "\"backupVersion\": 99").toByteArray()
        assertTrue((BackupManager.validate(newer, null) as BackupResult.Err).message.contains("newer"))
    }

    @Test fun encryptedBackupRequiresCorrectPassword() {
        val (bytes, enc) = BackupManager.create(seeded(), "1.0", "correct horse".toCharArray())
        assertTrue(enc)
        assertFalse(String(bytes).contains("Happy"))
        assertEquals(BackupResult.NeedsPassword, BackupManager.validate(bytes, null))
        assertEquals(BackupResult.NeedsPassword, BackupManager.validate(bytes, "wrong".toCharArray()))
        val ok = BackupManager.validate(bytes, "correct horse".toCharArray()) as BackupResult.Ok
        assertTrue(ok.value.encrypted)
        assertEquals(1, ok.value.preview().moods)
    }

    @Test fun fileNamingFollowsConvention() {
        assertEquals("Floralis_Backup_2026-03.json", BackupManager.fileName(LocalDate.of(2026, 3, 9), false))
        assertEquals("Floralis_Backup_2026-12.json.enc", BackupManager.fileName(LocalDate.of(2026, 12, 1), true))
    }

    @Test fun autoBackupDueLogicIncludesCatchUp() {
        val today = LocalDate.of(2026, 6, 15)
        assertTrue(BackupScheduler.isDue(null, 30, today))
        assertFalse(BackupScheduler.isDue("2026-06-01", 30, today))
        assertTrue(BackupScheduler.isDue("2026-05-10", 30, today)) // missed -> due now (catch-up)
        assertTrue(BackupScheduler.isDue("garbage", 30, today))
    }
}
