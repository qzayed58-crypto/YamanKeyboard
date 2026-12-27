package com.yaman.keyboard.voice

import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL
import kotlin.concurrent.thread
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GroqTranscriptCorrectorTest {
    private class Response(val status: Int, val body: String)

    private fun reply(text: String) = Response(
        200,
        JSONObject().put("choices", JSONArray().put(JSONObject().put("message", JSONObject().put("content", text)))).toString(),
    )

    private fun correct(input: String, response: Response): String {
        val socket = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val server = thread(isDaemon = true) {
            runCatching {
                socket.accept().use { client ->
                    val stream = client.getInputStream()
                    val header = StringBuilder()
                    while (!header.endsWith("\r\n\r\n")) header.append(stream.read().toChar())
                    var left = header.lineSequence().first { it.startsWith("Content-Length:", ignoreCase = true) }
                        .substringAfter(':').trim().toInt()
                    while (left-- > 0) stream.read()
                    val bytes = response.body.toByteArray(Charsets.UTF_8)
                    client.getOutputStream().apply {
                        write("HTTP/1.1 ${response.status} X\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        write(bytes)
                        flush()
                    }
                }
            }
        }
        return try {
            GroqTranscriptCorrector(URL("http://127.0.0.1:${socket.localPort}/chat")).correct(input, "unit-test-key")
        } finally {
            server.join(2_000)
            socket.close()
        }
    }

    @Test fun spellingFixIsUsed() {
        assertEquals("ذهبت إلى المدرسة صباحا", correct("زهبت الى المدرسه سباحا", reply("ذهبت إلى المدرسة صباحا")))
    }

    @Test fun failureKeepsTheTranscript() {
        assertEquals("زهبت الى السوق", correct("زهبت الى السوق", Response(429, "")))
        assertEquals("زهبت الى السوق", correct("زهبت الى السوق", Response(200, "not json")))
    }

    @Test fun answersAndChangedNumbersAreRejected() {
        assertFalse(
            GroqTranscriptCorrector.isSafeCorrection(
                "ما هي عاصمة اليمن",
                "عاصمة اليمن هي صنعاء وهي من أقدم المدن المأهولة في العالم",
            ),
        )
        assertFalse(GroqTranscriptCorrector.isSafeCorrection("الساعه 5", "الساعة 6"))
        assertTrue(GroqTranscriptCorrector.isSafeCorrection("الساعه ٥", "الساعة 5"))
    }
}
