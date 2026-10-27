package com.example.data

import com.example.data.repository.NewPipeDataSource
import org.junit.Test

/**
 * Test chẩn đoán tạm thời: in ra kế hoạch phát NewPipe trả về trên CI.
 * Không assert để log vẫn có ích khi YouTube chặn/đổi API.
 */
class PlaybackDiagnosticTest {

    @Test
    fun `print newpipe playback plan`() {
        val ids = listOf("dQw4w9WgXcQ", "9bZkp7q19f0", "kJQP7kiw5Fk")

        ids.forEach { id ->
            val infoResult = runCatching { NewPipeDataSource.streams(id) }
            val info = infoResult.getOrNull()
            println(
                "PLAYBACK_DIAG id=$id infoError=${infoResult.exceptionOrNull()?.javaClass?.simpleName} " +
                    "name=${info?.name} errors=${info?.errors?.map { it.javaClass.simpleName }}"
            )

            val planResult = runCatching { NewPipeDataSource.playbackAndRelatedBlocking(id) }
            val pair = planResult.getOrNull()
            val plan = pair?.first
            println(
                "PLAYBACK_DIAG id=$id planError=${planResult.exceptionOrNull()?.javaClass?.simpleName} " +
                    "candidates=${plan?.candidates?.map { it.mimeType }} " +
                    "qualities=${plan?.qualities} live=${plan?.isLive} related=${pair?.second?.size}"
            )
            plan?.candidates?.forEachIndexed { index, source ->
                println(
                    "PLAYBACK_DIAG id=$id candidate$index mime=${source.mimeType} " +
                        "uri=${source.uri.take(120)}"
                )
            }
        }
    }
}
