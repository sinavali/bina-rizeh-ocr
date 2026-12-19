package app.bina.ocr.archive

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class ArchiveEntry(
    val id: String,
    val title: String,
    val sourceUri: String,
    val text: String,
    val createdAt: Long,
    val modelId: String
)

/** Small local-only archive. No document text leaves the app. */
class ArchiveStore(context: Context) {
    private val preferences = context.getSharedPreferences("bina_archive_v1", Context.MODE_PRIVATE)

    @Synchronized
    fun list(): List<ArchiveEntry> {
        val array = runCatching { JSONArray(preferences.getString(KEY, "[]")) }.getOrNull()
            ?: JSONArray()
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                add(
                    ArchiveEntry(
                        id = item.optString("id"),
                        title = item.optString("title"),
                        sourceUri = item.optString("sourceUri"),
                        text = item.optString("text"),
                        createdAt = item.optLong("createdAt"),
                        modelId = item.optString("modelId")
                    )
                )
            }
        }.sortedByDescending { it.createdAt }
    }

    @Synchronized
    fun save(entry: ArchiveEntry) {
        val entries = list().filterNot { it.id == entry.id }.toMutableList()
        entries.add(entry)
        persist(entries.sortedByDescending { it.createdAt })
    }

    @Synchronized
    fun create(title: String, uri: String, text: String, modelId: String): ArchiveEntry =
        ArchiveEntry(UUID.randomUUID().toString(), title, uri, text, System.currentTimeMillis(), modelId)
            .also(::save)

    @Synchronized
    fun delete(id: String) = persist(list().filterNot { it.id == id })

    private fun persist(entries: List<ArchiveEntry>) {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(JSONObject().apply {
                put("id", entry.id)
                put("title", entry.title)
                put("sourceUri", entry.sourceUri)
                put("text", entry.text)
                put("createdAt", entry.createdAt)
                put("modelId", entry.modelId)
            })
        }
        check(preferences.edit().putString(KEY, array.toString()).commit()) {
            "ذخیرهٔ بایگانی روی دستگاه انجام نشد."
        }
    }

    private companion object { const val KEY = "entries" }
}
