package com.claristatus.app.domain

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import android.media.MediaMetadataRetriever

data class RecentProject(val id: Long, val label: String, val convertedPath: String, val quality: String, val createdAt: Long, val width: Int? = null, val height: Int? = null, val bitrate: Long? = null, val sizeBytes: Long? = null, val sha256: String? = null)

/** Local-only recent projects. Converted file is app-owned (filesDir);
 *  source Uri is never stored. Cap 20, delete removes metadata + copy. */
object RecentProjects {
    private fun file(ctx: Context) = File(ctx.filesDir, "recent-projects.json")
    fun list(ctx: Context): List<RecentProject> = runCatching {
        val arr = JSONArray(file(ctx).takeIf { it.exists() }?.readText() ?: "[]")
        (0 until arr.length()).mapNotNull { runCatching { val o = arr.getJSONObject(it)
            RecentProject(o.getLong("id"), o.getString("label"), o.getString("path"), o.getString("quality"), o.getLong("createdAt"), o.optInt("width").takeIf{it>0}, o.optInt("height").takeIf{it>0}, o.optLong("bitrate").takeIf{it>0}, o.optLong("sizeBytes").takeIf{it>0}, o.optString("sha256").ifBlank{null}) }.getOrNull() }
    }.getOrDefault(emptyList())
    fun add(ctx: Context, converted: File, quality: String) {
        val dir = File(ctx.filesDir, "recent").apply { mkdirs() }
        val key = (converted.absolutePath + converted.length()).hashCode().toUInt()
        val copy = File(dir, "$key-${converted.name}")
        if (list(ctx).any { it.convertedPath == copy.absolutePath }) return
        runCatching { converted.copyTo(copy, overwrite = true) }.getOrElse { copy.delete(); return }
        val r = measure(copy); val all = listOf(RecentProject(key.toLong(), converted.name, copy.absolutePath, quality, System.currentTimeMillis(), r.first, r.second, r.third, copy.length().takeIf{it>0}, sha256(copy))) + list(ctx)
        val items = all.distinctBy { it.convertedPath }.take(20)
        all.drop(20).forEach { File(it.convertedPath).delete() }
        save(ctx, items)
    }
    fun delete(ctx: Context, id: Long) {
        val items = list(ctx); items.firstOrNull { it.id == id }?.let { File(it.convertedPath).delete() }
        save(ctx, items.filter { it.id != id })
    }
    private fun measure(f: File): Triple<Int?,Int?,Long?> = runCatching { val m=MediaMetadataRetriever(); try { m.setDataSource(f.absolutePath); val w=m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull(); val h=m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull(); val rot=m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0; val swap=rot==90||rot==270; Triple(if(swap) h else w, if(swap) w else h, m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()) } finally { m.release() } }.getOrDefault(Triple(null,null,null))
    private fun sha256(f: File): String? = runCatching { val d=MessageDigest.getInstance("SHA-256"); f.inputStream().use{ val b=ByteArray(8192); while(true){ val n=it.read(b); if(n<0) break; d.update(b,0,n)} }; d.digest().joinToString(""){"%02x".format(it)} }.getOrNull()
    private fun save(ctx: Context, items: List<RecentProject>) {
        val arr = JSONArray(); items.forEach { arr.put(JSONObject()
            .put("id", it.id).put("label", it.label).put("path", it.convertedPath)
            .put("quality", it.quality).put("createdAt", it.createdAt).put("width", it.width).put("height", it.height).put("bitrate", it.bitrate).put("sizeBytes", it.sizeBytes).put("sha256", it.sha256)) }
        runCatching { file(ctx).writeText(arr.toString()) }
    }
}
