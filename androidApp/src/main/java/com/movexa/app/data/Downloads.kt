package com.movexa.app.data

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class DownloadStatus { QUEUED, DOWNLOADING, PAUSED, COMPLETED, FAILED }

data class DownloadRecord(
    val downloadId: Long,
    val item: MediaItem,
    val streamLabel: String,
    val streamUrl: String,
    val filePath: String,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val downloadedBytes: Long = 0,
    val totalBytes: Long = 0,
) {
    val progress: Float
        get() = if (totalBytes > 0) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
    val file: File get() = File(filePath)
    val existsOnDisk: Boolean get() = file.exists() && file.length() > 0
}

/**
 * Offline downloads backed by Android's DownloadManager (system service:
 * survives app restarts, shows system progress notification).
 */
object Downloads {
    private lateinit var appContext: Context
    private val manager: DownloadManager
        get() = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private fun downloadDir(): File =
        File(appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "Movexa")
            .apply { mkdirs() }

    fun records(): List<DownloadRecord> {
        val array = Store.downloadRecords()
        return List(array.length()) { i ->
            val o = array.getJSONObject(i)
            DownloadRecord(
                downloadId = o.optLong("downloadId"),
                item = MediaItem.fromJson(o.getJSONObject("item")),
                streamLabel = o.optString("streamLabel"),
                streamUrl = o.optString("streamUrl"),
                filePath = o.optString("filePath"),
            )
        }.map { refreshStatus(it) }
    }

    private fun saveRecords(list: List<DownloadRecord>) {
        val array = JSONArray()
        list.forEach { r ->
            array.put(JSONObject().apply {
                put("downloadId", r.downloadId)
                put("item", r.item.toJson())
                put("streamLabel", r.streamLabel)
                put("streamUrl", r.streamUrl)
                put("filePath", r.filePath)
            })
        }
        Store.saveDownloadRecords(array)
    }

    /** Queue a download. Returns the record, or throws with a user message. */
    fun enqueue(item: MediaItem, stream: StreamOption): DownloadRecord {
        if (stream.isLive || stream.url.contains(".m3u8")) {
            throw IllegalArgumentException("Live streams cannot be downloaded for offline playback.")
        }
        val existing = records().firstOrNull {
            it.item.key == item.key && it.streamUrl == stream.url &&
                it.status != DownloadStatus.FAILED
        }
        if (existing != null) return existing

        val extension = stream.url.substringBefore("?")
            .substringAfterLast(".", "mp4").take(5).ifBlank { "mp4" }
        val safeTitle = item.title.replace(Regex("[^A-Za-z0-9 _-]"), "").trim()
            .ifBlank { "video" }
        val file = File(downloadDir(), "$safeTitle-${item.id.hashCode()}.$extension")
        if (file.exists()) file.delete()

        val request = DownloadManager.Request(Uri.parse(stream.url)).apply {
            setTitle(item.title)
            setDescription("Movexa · ${stream.label}")
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationUri(Uri.fromFile(file))
            setAllowedOverMetered(true)
            setAllowedOverRoaming(true)
            stream.headers.forEach { (k, v) -> addRequestHeader(k, v) }
        }
        val id = manager.enqueue(request)
        val record = DownloadRecord(id, item, stream.label, stream.url, file.absolutePath)
        saveRecords(records().filterNot { it.downloadId == id } + record)
        return record
    }

    /** Refresh one record's status/progress from DownloadManager. */
    fun refreshStatus(record: DownloadRecord): DownloadRecord {
        val query = DownloadManager.Query().setFilterById(record.downloadId)
        manager.query(query)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val status = when (cursor.getInt(
                    cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
                )) {
                    DownloadManager.STATUS_SUCCESSFUL -> DownloadStatus.COMPLETED
                    DownloadManager.STATUS_RUNNING -> DownloadStatus.DOWNLOADING
                    DownloadManager.STATUS_PAUSED -> DownloadStatus.PAUSED
                    DownloadManager.STATUS_FAILED -> DownloadStatus.FAILED
                    else -> DownloadStatus.QUEUED
                }
                val downloaded = cursor.getLong(
                    cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                )
                val total = cursor.getLong(
                    cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                )
                return record.copy(
                    status = status,
                    downloadedBytes = downloaded,
                    totalBytes = if (total > 0) total else record.totalBytes,
                )
            }
        }
        // Not known to DownloadManager anymore: completed file or gone.
        return if (record.existsOnDisk) {
            record.copy(
                status = DownloadStatus.COMPLETED,
                downloadedBytes = record.file.length(),
                totalBytes = record.file.length(),
            )
        } else {
            record.copy(status = DownloadStatus.FAILED)
        }
    }

    fun cancel(record: DownloadRecord) {
        runCatching { manager.remove(record.downloadId) }
        runCatching { record.file.delete() }
        saveRecords(records().filterNot { it.downloadId == record.downloadId })
    }

    fun delete(record: DownloadRecord) = cancel(record)

    fun retry(record: DownloadRecord): DownloadRecord {
        cancel(record)
        return enqueue(record.item, StreamOption(record.streamLabel, record.streamUrl))
    }

    fun totalDownloadedBytes(): Long =
        records().filter { it.existsOnDisk }.sumOf { it.file.length() }

    fun clearAll() {
        records().forEach { runCatching { manager.remove(it.downloadId) } }
        downloadDir().listFiles()?.forEach { it.delete() }
        Store.saveDownloadRecords(JSONArray())
    }

    fun completedFor(item: MediaItem): DownloadRecord? =
        records().firstOrNull {
            it.item.key == item.key && it.status == DownloadStatus.COMPLETED && it.existsOnDisk
        }
}
