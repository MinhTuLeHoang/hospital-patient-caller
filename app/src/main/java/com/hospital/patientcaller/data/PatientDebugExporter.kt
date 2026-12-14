package com.hospital.patientcaller.data

import android.content.Context
import com.hospital.patientcaller.audio.AudioStageAnalyzer
import com.hospital.patientcaller.audio.PcmAudioProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Đóng gói gói dữ liệu chẩn đoán (.zip) cho 1 lượt gọi bệnh nhân:
 * - raw.wav: Âm thanh gốc lúc thu từ Micro (trước lọc ồn, gain, trim, normalize)
 * - output.wav: Âm thanh thành phẩm sau DSP
 * - debug_info.json: Thông số dB của raw/output, toàn bộ AppSettings và AppLogger gần nhất
 */
object PatientDebugExporter {

    suspend fun exportZip(
        context: Context,
        record: PatientCallRecord,
        historyRepository: HistoryRepository,
        settings: AppSettings,
        appVersionName: String,
        reasonNote: String? = null
    ): File = withContext(Dispatchers.IO) {
        val exportDir = prepareExportCacheDir(context)

        val timeTag = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(record.timestampMs))
        val zipFile = File(exportDir, "debug_$timeTag.zip")

        val outputFile = File(record.wavFilePath)
        val rawFile = historyRepository.rawWavFileFor(record.wavFilePath)
        val infoJson = buildDebugInfoJson(record, rawFile, outputFile, settings, appVersionName)

        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            if (rawFile.exists() && rawFile.length() > 44L) {
                addFileToZip(zos, rawFile, "raw.wav")
            }
            if (outputFile.exists() && outputFile.length() > 44L) {
                addFileToZip(zos, outputFile, "output.wav")
            }
            zos.putNextEntry(ZipEntry("debug_info.json"))
            zos.write(infoJson.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
            writeReasonEntryIfPresent(
                zos = zos,
                reasonNote = reasonNote,
                appVersionName = appVersionName,
                contextLine = "Bệnh nhân: ${record.label} (${record.id})"
            )
        }

        zipFile
    }

    fun writeReasonEntryIfPresent(
        zos: ZipOutputStream,
        reasonNote: String?,
        appVersionName: String,
        contextLine: String? = null
    ) {
        val cleanReason = reasonNote?.trim().orEmpty()
        if (cleanReason.isEmpty()) return

        val exportedAt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val markdown = buildString {
            appendLine("# Debug Reason")
            appendLine()
            appendLine("- **Exported at:** $exportedAt")
            appendLine("- **App version:** $appVersionName")
            if (!contextLine.isNullOrBlank()) {
                appendLine("- **Context:** $contextLine")
            }
            appendLine()
            appendLine("## Ghi chú trải nghiệm")
            appendLine()
            appendLine(cleanReason)
        }
        zos.putNextEntry(ZipEntry("REASON.md"))
        zos.write(markdown.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }

    internal fun prepareExportCacheDir(context: Context): File =
        File(context.cacheDir, "debug_exports").apply {
            if (!exists()) mkdirs()
            val cutoff = System.currentTimeMillis() - 3600_000L
            listFiles()?.forEach { f ->
                if (f.lastModified() < cutoff) runCatching { f.delete() }
            }
        }

    internal fun addFileToZip(zos: ZipOutputStream, file: File, entryName: String) {
        zos.putNextEntry(ZipEntry(entryName))
        BufferedInputStream(FileInputStream(file)).use { bis ->
            val buf = ByteArray(8192)
            var n: Int
            while (bis.read(buf).also { n = it } > 0) {
                zos.write(buf, 0, n)
            }
        }
        zos.closeEntry()
    }

    internal fun buildDebugInfoJson(
        record: PatientCallRecord,
        rawFile: File,
        outputFile: File,
        settings: AppSettings,
        appVersionName: String
    ): String {
        val root = JSONObject()
        root.put("appVersion", appVersionName)
        root.put("exportedAt", SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()))

        root.put("record", JSONObject().apply {
            put("id", record.id)
            put("label", record.label)
            put("timestampMs", record.timestampMs)
            put("callCount", record.callCount)
            put("status", record.status.name)
            put("hasRawWav", rawFile.exists())
            put("hasOutputWav", outputFile.exists())
        })

        root.put("rawMetrics", analyzeWavMetrics(rawFile))
        root.put("outputMetrics", analyzeWavMetrics(outputFile))
        root.put("settings", JSONObject(SettingsJsonSerializer.toJson(settings, appVersionName)).optJSONObject("settings"))

        val logsArray = JSONArray()
        AppLogger.logs.value.takeLast(80).forEach { entry ->
            logsArray.put("[${entry.level.name}] ${entry.tag}: ${entry.message}")
        }
        root.put("recentLogs", logsArray)

        return root.toString(2)
    }

    private fun analyzeWavMetrics(wavFile: File): JSONObject {
        val obj = JSONObject()
        if (!wavFile.exists() || wavFile.length() <= 44L) {
            obj.put("available", false)
            return obj
        }
        val maxSamples = PcmAudioProcessor.SAMPLE_RATE * 15
        val buf = ShortArray(maxSamples)
        val count = PcmAudioProcessor.readWavIntoBuffer(wavFile, buf, PcmAudioProcessor.SAMPLE_RATE)
        if (count <= 0) {
            obj.put("available", false)
            return obj
        }
        val m = AudioStageAnalyzer.analyze(buf, 0, count, PcmAudioProcessor.SAMPLE_RATE)
        obj.put("available", true)
        obj.put("durationMs", m.durationMs)
        obj.put("noiseFloorDb", m.noiseFloorDb.toDouble())
        obj.put("rmsDb", m.rmsDb.toDouble())
        obj.put("peakDb", m.peakDb.toDouble())
        obj.put("estimatedSnrDb", m.estimatedSnrDb.toDouble())
        obj.put("clippingPercent", m.clippingPercent.toDouble())
        return obj
    }
}
