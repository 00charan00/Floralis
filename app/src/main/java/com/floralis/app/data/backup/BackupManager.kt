package com.floralis.app.data.backup

import com.floralis.app.data.models.AppData
import com.floralis.app.data.repository.FloralisRepository
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

const val BACKUP_FORMAT_VERSION = 1
const val APP_NAME = "Floralis"

@Serializable
data class BackupEnvelope(
    val app: String = APP_NAME,
    val createdAt: String,
    val backupVersion: Int = BACKUP_FORMAT_VERSION,
    val appVersion: String,
    val categories: List<String>,
    /** SHA-256 (hex) of the compact JSON encoding of [data]. */
    val checksum: String,
    val data: AppData,
)

data class BackupPreview(
    val createdAt: String, val backupVersion: Int, val appVersion: String,
    val periods: Int, val moods: Int, val symptoms: Int, val weights: Int, val medications: Int,
    val encrypted: Boolean,
)

sealed class BackupResult<out T> {
    data class Ok<T>(val value: T) : BackupResult<T>()
    data class Err(val message: String) : BackupResult<Nothing>()
    /** The file is encrypted and needs (or has the wrong) password. */
    data object NeedsPassword : BackupResult<Nothing>()
}

/** A fully validated backup, held in memory until the user confirms the restore. */
class ValidatedBackup(val envelope: BackupEnvelope, val encrypted: Boolean) {
    fun preview() = BackupPreview(
        envelope.createdAt, envelope.backupVersion, envelope.appVersion,
        envelope.data.periods.size, envelope.data.moods.size, envelope.data.symptoms.size,
        envelope.data.weights.size, envelope.data.medications.size, encrypted,
    )
}

object BackupManager {
    private val compact = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val pretty = Json { prettyPrint = true; encodeDefaults = true; ignoreUnknownKeys = true }
    private val ENC_MAGIC = "FLRENC1\n".toByteArray()
    private const val PBKDF_ITERATIONS = 210_000

    /** Credentials that are device-specific or secret never leave the device in a backup. */
    private fun sanitized(d: AppData) = d.copy(
        settings = d.settings.copy(pinHash = null, pinSalt = null, pinLength = 0, backupFolderUri = null),
    )

    fun fileName(now: java.time.LocalDate, encrypted: Boolean): String =
        "Floralis_Backup_%04d-%02d.json".format(now.year, now.monthValue) + if (encrypted) ".enc" else ""

    fun mimeType(encrypted: Boolean) = if (encrypted) "application/octet-stream" else "application/json"

    /** Builds the backup bytes. Returns the bytes and whether they are encrypted. */
    fun create(repo: FloralisRepository, appVersion: String, password: CharArray? = null): Pair<ByteArray, Boolean> {
        val data = sanitized(repo.data.value)
        val digest = checksumOf(compact.encodeToJsonElement(AppData.serializer(), data))
        val envelope = BackupEnvelope(
            createdAt = Instant.now().toString(), appVersion = appVersion,
            categories = listOf("profile", "settings", "periods", "moods", "symptoms", "weights", "medications", "reminders", "events"),
            checksum = digest, data = data,
        )
        val json = pretty.encodeToString(BackupEnvelope.serializer(), envelope).toByteArray()
        val encrypted = password != null && password.isNotEmpty()
        return (if (encrypted) encrypt(json, password!!) else json) to encrypted
    }

    /** Parses and fully validates [bytes] without touching existing data. */
    fun validate(bytes: ByteArray, password: CharArray?): BackupResult<ValidatedBackup> {
        var content = bytes
        var encrypted = false
        if (bytes.size > ENC_MAGIC.size && bytes.copyOf(ENC_MAGIC.size).contentEquals(ENC_MAGIC)) {
            encrypted = true
            if (password == null || password.isEmpty()) return BackupResult.NeedsPassword
            content = try { decrypt(bytes, password) } catch (_: Exception) { return BackupResult.NeedsPassword }
        }
        // Parse once as a JSON tree: the checksum is verified against the data exactly as it is stored in the file,
        // not against a re-encoded copy. Re-encoding through today's model would change the bytes whenever a later app
        // version adds or removes a field and wrongly reject every older backup.
        val root = try { compact.parseToJsonElement(String(content)).jsonObject }
        catch (_: Exception) { return BackupResult.Err("This file isn't a valid Floralis backup, or it is corrupted.") }
        val env = try { compact.decodeFromJsonElement(BackupEnvelope.serializer(), root) }
        catch (_: Exception) { return BackupResult.Err("This file isn't a valid Floralis backup, or it is corrupted.") }
        if (env.app != APP_NAME) return BackupResult.Err("This backup was not created by Floralis.")
        if (env.backupVersion > BACKUP_FORMAT_VERSION)
            return BackupResult.Err("This backup was made by a newer version of Floralis (format ${env.backupVersion}). Please update the app.")
        if (env.backupVersion < 1) return BackupResult.Err("Unsupported backup version.")
        val storedData = root["data"] ?: return BackupResult.Err("This file isn't a valid Floralis backup, or it is corrupted.")
        if (checksumOf(storedData) != env.checksum)
            return BackupResult.Err("The integrity check failed: this backup has been modified or is corrupted. Your current data was not changed.")
        return BackupResult.Ok(ValidatedBackup(env, encrypted))
    }

    /** Applies a validated backup. The PIN and backup folder on this device are preserved. */
    suspend fun restore(repo: FloralisRepository, v: ValidatedBackup) {
        val cur = repo.data.value.settings
        val restored = v.envelope.data.copy(
            settings = v.envelope.data.settings.copy(
                // The PIN hash, salt and length must stay together or the lock screen would expect the wrong length.
                pinHash = cur.pinHash, pinSalt = cur.pinSalt, pinLength = cur.pinLength, biometric = cur.biometric && cur.pinHash != null,
                backupFolderUri = cur.backupFolderUri,
            ),
        )
        repo.replaceAll(restored)
    }

    /** SHA-256 (hex) of the compact canonical JSON of [data]. Key order and number literals are preserved as stored. */
    internal fun checksumOf(data: kotlinx.serialization.json.JsonElement): String =
        MessageDigest.getInstance("SHA-256").digest(data.toString().toByteArray(Charsets.UTF_8)).toHex()

    // ---- Encryption: AES-256-GCM with a PBKDF2-HMAC-SHA256 derived key (standard JCA primitives only) ----

    private fun key(password: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, PBKDF_ITERATIONS, 256)
        val k = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(k, "AES")
    }

    fun encrypt(plain: ByteArray, password: CharArray): ByteArray {
        val rnd = SecureRandom()
        val salt = ByteArray(16).also(rnd::nextBytes)
        val iv = ByteArray(12).also(rnd::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv))
        return ENC_MAGIC + salt + iv + c.doFinal(plain)
    }

    fun decrypt(blob: ByteArray, password: CharArray): ByteArray {
        val o = ENC_MAGIC.size
        val salt = blob.copyOfRange(o, o + 16)
        val iv = blob.copyOfRange(o + 16, o + 28)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv))
        return c.doFinal(blob, o + 28, blob.size - o - 28)
    }

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
}
