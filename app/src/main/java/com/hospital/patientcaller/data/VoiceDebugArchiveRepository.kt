package com.hospital.patientcaller.data

import android.content.Context
import com.hospital.patientcaller.audio.PcmAudioProcessor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class ArchiveDay(val label: String) {
    TODAY("Hôm nay"),
    YESTERDAY("Hôm qua")
}

data class DayArchiveSummary(
    val day: ArchiveDay,
    val dateKey: String,
    val voiceCount: Int,
    val ambientCount: Int,
    val totalBytes: Long
)

/**
 * Lưu trữ toàn bộ lượt thu giọng nói phục vụ debug nhiễu nền trong 2 ngày (Hôm nay & Hôm qua).
 * - Mỗi lượt lưu: raw.wav, output.wav, debug_info.json trong thư mục riêng.
 * - Mọi thao tác I/O & dọn dẹp chạy hoàn toàn trên background single-thread (Dispatchers.IO.limitedParallelism(1)),
 *   không bao giờ block Main Thread hay làm chậm luồng thu/phát âm thanh.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VoiceDebugArchiveRepository(
    private val context: Context,
    private val rootDirOverride: File? = null
) {
    private val archiveDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val archiveScope = CoroutineScope(SupervisorJob() + archiveDispatcher)

    private val archiveRoot: File
        get() = (rootDirOverride ?: File(context.filesDir, "voice_debug_archive")).apply {
            if (!exists()) mkdirs()
        }

    @Volatile
    private var lastCleanedDateKey: String? = null

    init {
        archiveScope.launch {
            cleanupExpiredDaysInternal(System.currentTimeMillis())
        }
    }

    /**
     * Fire-and-forget trên background thread: copy raw.wav, output.wav và ghi debug_info.json.
     * Không làm chậm luồng gọi bệnh nhân hay Main Thread.
     */
    fun archiveVoiceAsync(
        record: PatientCallRecord,
        rawFile: File,
        outputFile: File,
        settings: AppSettings,
        appVersionName: String
    ) {
        archiveScope.launch {
            runCatching {
                val nowMs = record.timestampMs
                val todayKey = dateKeyForOffset(nowMs, 0)
                if (lastCleanedDateKey != todayKey) {
                    cleanupExpiredDaysInternal(nowMs)
                }

                val dayDir = File(archiveRoot, todayKey).apply { if (!exists()) mkdirs() }
                val timePart = SimpleDateFormat("HHmmss_SSS", Locale.US).format(Date(nowMs))
                val entryDir = File(dayDir, "${timePart}_${record.id}").apply { if (!exists()) mkdirs() }

                val archivedRaw = File(entryDir, "raw.wav")
                val archivedOut = File(entryDir, "output.wav")
                if (rawFile.exists() && rawFile.length() > 44L) {
                    rawFile.copyTo(archivedRaw, overwrite = true)
                }
                if (outputFile.exists() && outputFile.length() > 44L) {
                    outputFile.copyTo(archivedOut, overwrite = true)
                }

                val infoJson = PatientDebugExporter.buildDebugInfoJson(
                    record = record,
                    rawFile = archivedRaw,
                    outputFile = archivedOut,
                    settings = settings,
                    appVersionName = appVersionName
                )
                File(entryDir, "debug_info.json").writeText(infoJson, Charsets.UTF_8)
            }.onFailure { err ->
                AppLogger.warn("VoiceArchive", "Không thể lưu log voice ${record.id}: ${err.message}")
            }
        }
    }

    fun archiveAmbientNoiseAsync(
        pcmCopy: ShortArray,
        sampleRate: Int,
        timestampMs: Long = System.currentTimeMillis()
    ) {
        if (pcmCopy.isEmpty()) return
        archiveScope.launch {
            runCatching {
                val todayKey = dateKeyForOffset(timestampMs, 0)
                if (lastCleanedDateKey != todayKey) {
                    cleanupExpiredDaysInternal(timestampMs)
                }
                val ambientDir = File(File(archiveRoot, todayKey), AMBIENT_DIR_NAME).apply {
                    if (!exists()) mkdirs()
                }
                val timePart = SimpleDateFormat("HHmmss_SSS", Locale.US).format(Date(timestampMs))
                val outFile = File(ambientDir, "ambient_$timePart.wav")
                PcmAudioProcessor.writeWavFile(
                    file = outFile,
                    pcm = pcmCopy,
                    offset = 0,
                    length = pcmCopy.size,
                    sampleRate = sampleRate
                )
            }.onFailure { err ->
                AppLogger.warn("VoiceArchive", "Không thể lưu mẫu nhiễu nền: ${err.message}")
            }
        }
    }

    suspend fun getDaySummaries(nowMs: Long = System.currentTimeMillis()): List<DayArchiveSummary> =
        withContext(archiveDispatcher) {
            cleanupExpiredDaysInternal(nowMs)
            val todayKey = dateKeyForOffset(nowMs, 0)
            val yesterdayKey = dateKeyForOffset(nowMs, -1)
            listOf(
                summarizeDay(ArchiveDay.TODAY, todayKey),
                summarizeDay(ArchiveDay.YESTERDAY, yesterdayKey)
            )
        }

    suspend fun exportDayZip(
        day: ArchiveDay,
        nowMs: Long = System.currentTimeMillis()
    ): File? = withContext(archiveDispatcher) {
        cleanupExpiredDaysInternal(nowMs)
        val dateKey = when (day) {
            ArchiveDay.TODAY -> dateKeyForOffset(nowMs, 0)
            ArchiveDay.YESTERDAY -> dateKeyForOffset(nowMs, -1)
        }
        val dayDir = File(archiveRoot, dateKey)
        val voiceDirs = dayDir.listFiles()
            ?.filter { it.isDirectory && it.name != AMBIENT_DIR_NAME && hasVoiceFiles(it) }
            ?.sortedBy { it.name }
            .orEmpty()
        val ambientFiles = File(dayDir, AMBIENT_DIR_NAME).listFiles()
            ?.filter { it.isFile && it.extension.equals("wav", ignoreCase = true) && it.length() > 44L }
            ?.sortedBy { it.name }
            .orEmpty()
        if (voiceDirs.isEmpty() && ambientFiles.isEmpty()) return@withContext null

        val exportDir = PatientDebugExporter.prepareExportCacheDir(context)
        val zipFile = File(exportDir, "voice_history_$dateKey.zip")

        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            for (voiceDir in voiceDirs) {
                val files = voiceDir.listFiles()?.filter { it.isFile }?.sortedBy { it.name }.orEmpty()
                for (file in files) {
                    PatientDebugExporter.addFileToZip(zos, file, "${voiceDir.name}/${file.name}")
                }
            }
            for (ambientFile in ambientFiles) {
                PatientDebugExporter.addFileToZip(zos, ambientFile, "$AMBIENT_DIR_NAME/${ambientFile.name}")
            }
        }
        zipFile
    }

    internal fun cleanupExpiredDaysInternal(nowMs: Long) {
        val todayKey = dateKeyForOffset(nowMs, 0)
        val yesterdayKey = dateKeyForOffset(nowMs, -1)
        val root = archiveRoot
        root.listFiles()?.forEach { child ->
            if (child.name != todayKey && child.name != yesterdayKey) {
                runCatching { child.deleteRecursively() }
            }
        }
        lastCleanedDateKey = todayKey
    }

    private fun summarizeDay(day: ArchiveDay, dateKey: String): DayArchiveSummary {
        val dayDir = File(archiveRoot, dateKey)
        if (!dayDir.exists() || !dayDir.isDirectory) {
            return DayArchiveSummary(
                day = day,
                dateKey = dateKey,
                voiceCount = 0,
                ambientCount = 0,
                totalBytes = 0L
            )
        }
        val voiceDirs = dayDir.listFiles()
            ?.filter { it.isDirectory && it.name != AMBIENT_DIR_NAME && hasVoiceFiles(it) }
            .orEmpty()
        val ambientFiles = File(dayDir, AMBIENT_DIR_NAME).listFiles()
            ?.filter { it.isFile && it.extension.equals("wav", ignoreCase = true) && it.length() > 44L }
            .orEmpty()
        var totalBytes = 0L
        for (dir in voiceDirs) {
            dir.listFiles()?.forEach { f ->
                if (f.isFile) totalBytes += f.length()
            }
        }
        for (ambientFile in ambientFiles) {
            totalBytes += ambientFile.length()
        }
        return DayArchiveSummary(
            day = day,
            dateKey = dateKey,
            voiceCount = voiceDirs.size,
            ambientCount = ambientFiles.size,
            totalBytes = totalBytes
        )
    }

    companion object {
        private const val AMBIENT_DIR_NAME = "ambient_noise"
    }

    private fun hasVoiceFiles(dir: File): Boolean {
        val raw = File(dir, "raw.wav")
        val out = File(dir, "output.wav")
        return (raw.exists() && raw.length() > 44L) || (out.exists() && out.length() > 44L)
    }

    internal fun dateKeyForOffset(baseMs: Long, dayOffset: Int): String {
        val cal = Calendar.getInstance().apply {
            timeInMillis = baseMs
            if (dayOffset != 0) add(Calendar.DAY_OF_YEAR, dayOffset)
        }
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
    }
}
