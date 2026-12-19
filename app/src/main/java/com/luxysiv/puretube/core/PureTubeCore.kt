package com.luxysiv.puretube.core

/**
 * JNI façade mỏng: mọi quyết định/parse/cache nằm trong Rust core.
 *
 * Chỉ một symbol JNI duy nhất để giữ bề mặt bridge nhỏ. [method] và [payload]
 * đều là JSON; Rust trả về JSON string.
 */
internal object PureTubeCore {
    init {
        System.loadLibrary("puretube_core")
    }

    external fun call(method: String, payload: String): String
}
