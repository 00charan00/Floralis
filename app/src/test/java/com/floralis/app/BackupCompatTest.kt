package com.floralis.app

import com.floralis.app.data.backup.*
import com.floralis.app.data.models.*
import com.floralis.app.data.repository.FloralisRepository
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.MessageDigest

/** Backups made by other app versions must keep verifying; only real edits may fail the integrity check. */
class BackupCompatTest {
    @get:Rule val tmp = TemporaryFolder()
    private val compact = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    private fun repo(): FloralisRepository = runBlocking {
        FloralisRepository(tmp.newFolder()).also {
            it.load()
            it.updateProfile { p -> p.copy(name = "Sam", onboarded = true) }
            it.savePeriod(PeriodRecord("p", "2026-01-01", "2026-01-05"))
        }
    }

    private fun sha(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    /** Builds a backup file the way an *older or newer* app version would: a different set of fields in `data`. */
    private fun foreignBackup(mutate: (JsonObject) -> JsonObject): ByteArray {
        val base = String(BackupManager.create(repo(), "0.9").first)
        val root = compact.parseToJsonElement(base).jsonObject
        val data = mutate(root["data"]!!.jsonObject)
        val rewritten = JsonObject(root + mapOf("data" to data, "checksum" to JsonPrimitive(sha(data.toString()))))
        return rewritten.toString().toByteArray()
    }

    @Test fun backupWithFieldsRemovedByALaterVersionStillVerifiesAndRestores() = runBlocking {
        val bytes = foreignBackup { d ->
            // e.g. the old "journal" and "selfCare" features, which this version no longer has
            JsonObject(d + mapOf("journal" to JsonArray(emptyList()), "selfCare" to buildJsonObject { put("favourites", JsonArray(emptyList())) }))
        }
        val ok = BackupManager.validate(bytes, null) as BackupResult.Ok
        val target = FloralisRepository(tmp.newFolder()); target.load()
        BackupManager.restore(target, ok.value)
        assertEquals("Sam", target.data.value.profile.name)
        assertEquals(1, target.data.value.periods.size)
    }

    @Test fun backupMissingFieldsAddedByALaterVersionStillVerifies() {
        val bytes = foreignBackup { d -> JsonObject(d - "weights" - "medicationLogs") }   // older app had no weights
        val ok = BackupManager.validate(bytes, null) as BackupResult.Ok
        assertTrue(ok.value.envelope.data.weights.isEmpty())
    }

    @Test fun anActualEditIsStillDetected() {
        val bytes = foreignBackup { it }
        val edited = String(bytes).replace("\"Sam\"", "\"Eve\"").toByteArray()
        assertTrue(BackupManager.validate(edited, null) is BackupResult.Err)
    }

    @Test fun addingAFieldToAnExistingBackupIsDetected() {
        val bytes = String(foreignBackup { it })
        val injected = bytes.replace("\"profile\":{", "\"profile\":{\"injected\":true,")
        assertTrue(BackupManager.validate(injected.toByteArray(), null) is BackupResult.Err)
    }

    @Test fun restoreKeepsThisDevicesPinLengthTogetherWithItsHash() = runBlocking {
        val source = repo()
        source.updateSettings { it.copy(pinHash = "h1", pinSalt = "s1", pinLength = 6) }
        val bytes = BackupManager.create(source, "1.0").first
        assertFalse("PIN material must never be written to a backup", String(bytes).contains("\"pinLength\": 6"))

        val device = FloralisRepository(tmp.newFolder()); device.load()
        device.updateSettings { it.copy(pinHash = "h2", pinSalt = "s2", pinLength = 4) }
        BackupManager.restore(device, (BackupManager.validate(bytes, null) as BackupResult.Ok).value)
        val s = device.data.value.settings
        assertEquals("h2", s.pinHash); assertEquals("s2", s.pinSalt); assertEquals(4, s.pinLength)
    }
}
