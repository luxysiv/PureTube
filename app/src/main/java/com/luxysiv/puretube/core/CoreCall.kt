package com.luxysiv.puretube.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Gọi Rust core trên IO thread; lỗi native được ném ra để repository phân loại. */
internal suspend fun coreCall(method: String, payload: JSONObject.() -> Unit = {}): String =
    withContext(Dispatchers.IO) {
        val request = JSONObject().apply(payload).toString()
        val raw = PureTubeCore.call(method, request)
        if (raw.startsWith("{")) {
            val parsed = runCatching { JSONObject(raw) }.getOrNull()
            val message = parsed?.optString("error").orEmpty()
            if (message.isNotBlank()) throw IllegalStateException("Rust core: $message")
        }
        raw
    }
