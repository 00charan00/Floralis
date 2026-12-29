package com.floralis.app.data.local

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream

/**
 * Atomic, mutex-guarded JSON file storage.
 *
 * Writes go to `<name>.tmp`, are fsynced, then renamed over the target. The previous good copy is kept as
 * `<name>.bak`; if the main file is corrupted on read, the backup is used, and if that fails too the
 * corrupted file is preserved as `<name>.corrupt` and defaults are returned.
 */
class JsonStore(private val dir: File) {
    val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }
    private val mutex = Mutex()

    init { dir.mkdirs() }

    suspend fun <T> read(name: String, serializer: KSerializer<T>, default: () -> T): T = mutex.withLock {
        readLocked(name, serializer, default)
    }

    suspend fun <T> write(name: String, serializer: KSerializer<T>, value: T) = mutex.withLock {
        writeLocked(name, serializer, value)
    }

    /** Read-modify-write under a single lock so concurrent updates never lose data. */
    suspend fun <T> update(name: String, serializer: KSerializer<T>, default: () -> T, transform: (T) -> T): T =
        mutex.withLock {
            val updated = transform(readLocked(name, serializer, default))
            writeLocked(name, serializer, updated)
            updated
        }

    suspend fun delete(name: String) = mutex.withLock {
        File(dir, name).delete(); File(dir, "$name.bak").delete(); File(dir, "$name.tmp").delete()
    }

    fun file(name: String) = File(dir, name)

    private fun <T> readLocked(name: String, serializer: KSerializer<T>, default: () -> T): T {
        val main = File(dir, name)
        val bak = File(dir, "$name.bak")
        if (!main.exists() && !bak.exists()) return default()
        if (main.exists()) {
            runCatching { return json.decodeFromString(serializer, main.readText()) }
            main.copyTo(File(dir, "$name.corrupt"), overwrite = true)
        }
        if (bak.exists()) {
            runCatching {
                val v = json.decodeFromString(serializer, bak.readText())
                writeLocked(name, serializer, v)
                return v
            }
        }
        return default()
    }

    private fun <T> writeLocked(name: String, serializer: KSerializer<T>, value: T) {
        val text = json.encodeToString(serializer, value)
        val main = File(dir, name)
        val tmp = File(dir, "$name.tmp")
        FileOutputStream(tmp).use { it.write(text.toByteArray()); it.fd.sync() }
        if (main.exists()) main.copyTo(File(dir, "$name.bak"), overwrite = true)
        if (!tmp.renameTo(main)) {
            tmp.copyTo(main, overwrite = true); tmp.delete()
        }
    }
}
