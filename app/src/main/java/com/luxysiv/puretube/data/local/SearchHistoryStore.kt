package com.luxysiv.puretube.data.local

import android.content.Context
import com.luxysiv.puretube.error.getOrElse
import com.luxysiv.puretube.error.runAppCatchingBlocking
import org.json.JSONArray

/**
 * Lịch sử tìm kiếm THẬT của người dùng, lưu bền trên thiết bị (SharedPreferences).
 *
 * Trước đây danh sách "tìm kiếm gần đây" bị set cứng trong ViewModel nên không
 * phản ánh việc sử dụng thực tế; lớp này thay bằng dữ liệu do chính người dùng tạo ra.
 */
class SearchHistoryStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): List<String> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return runAppCatchingBlocking {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                array.optString(index).trim().takeIf { it.isNotEmpty() }
            }
        }.getOrElse(emptyList())
    }

    fun add(query: String, limit: Int = 10): List<String> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return load()
        val updated = (listOf(trimmed) + load().filterNot { it.equals(trimmed, ignoreCase = true) })
            .take(limit)
        save(updated)
        return updated
    }

    /** Xoá một từ khoá khỏi lịch sử (nút X trên từng dòng). */
    fun remove(query: String): List<String> {
        val updated = load().filterNot { it.equals(query.trim(), ignoreCase = true) }
        save(updated)
        return updated
    }

    fun clear() {
        prefs.edit().remove(KEY_HISTORY).apply()
    }

    /** Thay toàn bộ lịch sử (dùng khi khôi phục bản sao lưu). */
    fun replaceAll(items: List<String>) {
        save(items.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(10))
    }

    private fun save(items: List<String>) {
        val array = JSONArray()
        items.forEach { array.put(it) }
        prefs.edit().putString(KEY_HISTORY, array.toString()).apply()
    }

    private companion object {
        const val PREFS_NAME = "puretube_search"
        const val KEY_HISTORY = "recent_searches"
    }
}
