package com.finanskokpit.data.local

import android.util.AtomicFile
import com.finanskokpit.data.model.BackupInfo
import com.finanskokpit.data.model.CoreData
import com.finanskokpit.data.model.HistoryData
import com.finanskokpit.data.model.Manifest
import com.finanskokpit.data.model.SCHEMA_VERSION
import com.finanskokpit.data.model.YearData
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest
import java.time.LocalDate

val AppJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    prettyPrint = false
}

fun sha256(bytes: ByteArray): String {
    val d = MessageDigest.getInstance("SHA-256").digest(bytes)
    val sb = StringBuilder(d.size * 2)
    for (b in d) sb.append(String.format("%02x", b))
    return sb.toString()
}

data class StorageProblem(
    val fileKey: String,
    val label: String,
    val message: String,
    val critical: Boolean,
    val suggestedBackup: String? = null,
)

data class LoadOutcome(
    val core: CoreData?,
    val years: Map<Int, YearData>,
    val history: HistoryData,
    val problems: List<StorageProblem>,
    val readOnly: Boolean,
    val firstRun: Boolean,
)

/** Dosya düzeni: data/core.json, data/years/YYYY.json, data/history.json, data/manifest.json */
class JsonStorage(val root: File) {
    val dataDir = File(root, "data")
    val yearsDir = File(dataDir, "years")
    val backupsDir = File(root, "backups")
    val corruptDir = File(root, "corrupt")
    val coreFile = File(dataDir, "core.json")
    val historyFile = File(dataDir, "history.json")
    val manifestFile = File(dataDir, "manifest.json")

    private var manifest = Manifest()

    fun yearFile(year: Int) = File(yearsDir, "$year.json")

    fun readBytes(file: File): ByteArray? = try {
        AtomicFile(file).readFully()
    } catch (e: FileNotFoundException) {
        null
    }

    fun writeBytes(file: File, bytes: ByteArray) {
        file.parentFile?.mkdirs()
        val af = AtomicFile(file)
        val out = af.startWrite()
        try {
            out.write(bytes)
            out.flush()
            af.finishWrite(out)
        } catch (e: Throwable) {
            af.failWrite(out)
            throw e
        }
    }

    private fun <T> encode(serializer: KSerializer<T>, value: T): ByteArray =
        AppJson.encodeToString(serializer, value).toByteArray(Charsets.UTF_8)

    private fun relKey(file: File): String = file.relativeTo(dataDir).path.replace('\\', '/')

    private fun writeTracked(file: File, bytes: ByteArray) {
        writeBytes(file, bytes)
        manifest = manifest.copy(files = manifest.files + (relKey(file) to sha256(bytes)))
    }

    fun writeCore(core: CoreData) = writeTracked(coreFile, encode(CoreData.serializer(), core))
    fun writeYear(year: YearData) = writeTracked(yearFile(year.year), encode(YearData.serializer(), year))
    fun writeHistory(history: HistoryData) = writeTracked(historyFile, encode(HistoryData.serializer(), history))
    fun writeManifest(now: Long) {
        manifest = manifest.copy(schemaVersion = SCHEMA_VERSION, lastWrite = now)
        writeBytes(manifestFile, encode(Manifest.serializer(), manifest))
    }

    fun deleteYearFile(year: Int) {
        val f = yearFile(year)
        if (f.exists()) f.delete()
        manifest = manifest.copy(files = manifest.files - relKey(f))
    }

    private fun moveToCorrupt(file: File, key: String): File {
        corruptDir.mkdirs()
        val target = File(corruptDir, "${key.replace('/', '-')}-${System.currentTimeMillis()}")
        if (!file.renameTo(target)) {
            file.copyTo(target, overwrite = true)
            file.delete()
        }
        return target
    }

    fun loadAll(backups: BackupManager): LoadOutcome {
        dataDir.mkdirs()
        yearsDir.mkdirs()
        val problems = mutableListOf<StorageProblem>()
        var readOnly = false

        // Manifest
        manifest = readBytes(manifestFile)?.let {
            runCatching { AppJson.decodeFromString(Manifest.serializer(), it.toString(Charsets.UTF_8)) }.getOrNull()
        } ?: Manifest()
        if (manifest.schemaVersion > SCHEMA_VERSION) {
            readOnly = true
            problems += StorageProblem(
                "manifest", "Sürüm", "Veriler uygulamanın daha yeni bir sürümüyle yazılmış. Salt okunur moddasınız; uygulamayı güncelleyin.", true,
            )
        }

        // Core
        var firstRun = false
        val coreBytes = readBytes(coreFile)
        val core: CoreData? = if (coreBytes == null) {
            firstRun = true
            null
        } else {
            val parsed = runCatching { AppJson.decodeFromString(CoreData.serializer(), coreBytes.toString(Charsets.UTF_8)) }.getOrNull()
            if (parsed == null) {
                moveToCorrupt(coreFile, "core.json")
                readOnly = true
                problems += StorageProblem(
                    "core.json", "Ayarlar ve tanımlar (core.json)", "Dosya okunamadı ve kenara taşındı.", true,
                    backups.latestValidBackupFor("core.json"),
                )
            }
            parsed
        }

        // Years
        val years = mutableMapOf<Int, YearData>()
        val files = yearsDir.listFiles()?.filter { it.isFile && it.name.matches(Regex("\\d{4}\\.json")) } ?: emptyList()
        for (f in files) {
            val year = f.name.substring(0, 4).toInt()
            val bytes = readBytes(f) ?: continue
            val parsed = runCatching { AppJson.decodeFromString(YearData.serializer(), bytes.toString(Charsets.UTF_8)) }.getOrNull()
            if (parsed == null) {
                moveToCorrupt(f, "years/${f.name}")
                readOnly = true
                problems += StorageProblem(
                    "years/${f.name}", "$year yılı kayıtları", "Dosya okunamadı ve kenara taşındı.", true,
                    backups.latestValidBackupFor("years/${f.name}"),
                )
            } else {
                years[year] = parsed.copy(year = year)
            }
        }

        // History (kritik değil)
        val historyBytes = readBytes(historyFile)
        val history = if (historyBytes == null) HistoryData() else {
            runCatching { AppJson.decodeFromString(HistoryData.serializer(), historyBytes.toString(Charsets.UTF_8)) }.getOrNull()
                ?: run {
                    moveToCorrupt(historyFile, "history.json")
                    problems += StorageProblem("history.json", "Değişiklik geçmişi", "Geçmiş dosyası okunamadı; yeni geçmiş başlatıldı.", false)
                    HistoryData()
                }
        }

        return LoadOutcome(core, years, history, problems, readOnly, firstRun && years.isEmpty())
    }

    companion object {
        fun validateFileBytes(key: String, bytes: ByteArray): Boolean = runCatching {
            val text = bytes.toString(Charsets.UTF_8)
            when {
                key == "core.json" -> AppJson.decodeFromString(CoreData.serializer(), text)
                key == "history.json" -> AppJson.decodeFromString(HistoryData.serializer(), text)
                key.startsWith("years/") -> AppJson.decodeFromString(YearData.serializer(), text)
                else -> Unit
            }
            true
        }.getOrDefault(false)
    }
}

data class BackupEntry(val name: String, val info: BackupInfo?, val sizeBytes: Long)

/** backups/YYYY-MM-DD/ klasörlerinde son 7 günün tam kopyası. */
class BackupManager(private val storage: JsonStorage) {
    private val dateDir = Regex("\\d{4}-\\d{2}-\\d{2}")
    private val keep = 7

    private fun dataFiles(): List<File> {
        val result = mutableListOf<File>()
        listOf(storage.coreFile, storage.historyFile, storage.manifestFile).filterTo(result) { it.exists() }
        storage.yearsDir.listFiles()?.filter { it.isFile && it.name.endsWith(".json") }?.let { result.addAll(it) }
        return result
    }

    private fun rel(file: File) = file.relativeTo(storage.dataDir).path.replace('\\', '/')

    fun list(): List<BackupEntry> {
        val dirs = storage.backupsDir.listFiles()?.filter { it.isDirectory && (it.name.matches(dateDir) || it.name.startsWith("pre-")) } ?: emptyList()
        return dirs.map { dir ->
            val info = File(dir, "backup.json").takeIf { it.exists() }?.let {
                runCatching { AppJson.decodeFromString(BackupInfo.serializer(), it.readText()) }.getOrNull()
            }
            BackupEntry(dir.name, info, dir.walkTopDown().filter { it.isFile }.sumOf { it.length() })
        }.sortedWith(compareBy<BackupEntry> { !it.name.matches(dateDir) }.thenByDescending { it.name })
    }

    private fun copyDataTo(target: File, recordCount: Int, now: Long) {
        val tmp = File(storage.backupsDir, ".tmp-${target.name}")
        tmp.deleteRecursively()
        tmp.mkdirs()
        for (f in dataFiles()) {
            val dest = File(tmp, rel(f))
            dest.parentFile?.mkdirs()
            val bytes = storage.readBytes(f) ?: continue
            dest.writeBytes(bytes)
            if (sha256(dest.readBytes()) != sha256(bytes)) {
                tmp.deleteRecursively()
                throw IllegalStateException("Yedek doğrulanamadı")
            }
        }
        File(tmp, "backup.json").writeText(AppJson.encodeToString(BackupInfo.serializer(), BackupInfo(recordCount, now)))
        target.deleteRecursively()
        if (!tmp.renameTo(target)) {
            tmp.copyRecursively(target, overwrite = true)
            tmp.deleteRecursively()
        }
    }

    /** Bugün için yedek yoksa alır. Boş veri, dolu bir yedeğin yerine yedek olarak kaydedilmez. */
    fun dailyBackupIfNeeded(today: LocalDate, recordCount: Int, now: Long) {
        storage.backupsDir.mkdirs()
        val target = File(storage.backupsDir, today.toString())
        if (target.exists()) return
        if (!storage.coreFile.exists()) return
        if (recordCount == 0 && list().any { (it.info?.recordCount ?: 0) > 0 }) return
        copyDataTo(target, recordCount, now)
        rotate()
    }

    fun snapshot(name: String, recordCount: Int, now: Long) {
        storage.backupsDir.mkdirs()
        if (!storage.coreFile.exists()) return
        copyDataTo(File(storage.backupsDir, name), recordCount, now)
    }

    private fun rotate() {
        val dated = storage.backupsDir.listFiles()?.filter { it.isDirectory && it.name.matches(dateDir) }
            ?.sortedByDescending { it.name } ?: return
        dated.drop(keep).forEach { it.deleteRecursively() }
    }

    fun latestValidBackupFor(key: String): String? {
        val dirs = storage.backupsDir.listFiles()?.filter { it.isDirectory && it.name.matches(dateDir) }
            ?.sortedByDescending { it.name } ?: return null
        for (d in dirs) {
            val f = File(d, key)
            if (f.exists() && JsonStorage.validateFileBytes(key, f.readBytes())) return d.name
        }
        return null
    }

    /** Tüm veriyi seçilen yedekle değiştirir. Önce mevcut durum pre-restore olarak saklanır. */
    fun restoreAll(name: String, currentRecordCount: Int, now: Long) {
        val src = File(storage.backupsDir, name)
        require(src.isDirectory) { "Yedek bulunamadı" }
        val files = src.walkTopDown().filter { it.isFile && it.name != "backup.json" }.toList()
        for (f in files) {
            val key = f.relativeTo(src).path.replace('\\', '/')
            if (key != "manifest.json" && !JsonStorage.validateFileBytes(key, f.readBytes())) {
                throw IllegalStateException("Yedekteki $key dosyası bozuk")
            }
        }
        if (name != "pre-restore") snapshot("pre-restore", currentRecordCount, now)
        storage.yearsDir.listFiles()?.forEach { if (it.isFile) it.delete() }
        for (f in files) {
            val key = f.relativeTo(src).path.replace('\\', '/')
            storage.writeBytes(File(storage.dataDir, key), f.readBytes())
        }
    }

    fun restoreFile(name: String, key: String) {
        val f = File(File(storage.backupsDir, name), key)
        val bytes = f.readBytes()
        require(JsonStorage.validateFileBytes(key, bytes)) { "Yedek dosyası geçersiz" }
        storage.writeBytes(File(storage.dataDir, key), bytes)
    }
}
