package com.zouhu.speedlimit.data.tts

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/** CE-022: MiMo TTS callTimeout, fast non-timeout retry, staleness drop, fallback, and HTTP timing. */
class TtsPlaybackPolicyTest {

    @Test
    fun `timeout exception detection covers socket timeout, OkHttp callTimeout, and wrapped causes`() {
        assertTrue(TtsPlaybackPolicy.isTimeoutException(SocketTimeoutException("read timed out")))
        assertTrue(TtsPlaybackPolicy.isTimeoutException(InterruptedIOException("timeout")))
        assertTrue(TtsPlaybackPolicy.isTimeoutException(IOException("wrapped", SocketTimeoutException("connect"))))
        assertFalse(TtsPlaybackPolicy.isTimeoutException(ConnectException("ECONNREFUSED")))
        assertFalse(TtsPlaybackPolicy.isTimeoutException(IOException("connection reset")))
    }

    @Test
    fun `retry policy allows one fast non-timeout disconnect and blocks timeouts or slow failures`() {
        assertEquals(4_500L, TtsPlaybackPolicy.CALL_TIMEOUT_MS)
        assertEquals(1_500L, TtsPlaybackPolicy.FAST_RETRY_MAX_ELAPSED_MS)
        assertEquals(6_000L, TtsPlaybackPolicy.MAX_SPEECH_AGE_MS)

        // Fast non-timeout disconnect (<= 1.5 s): retry once.
        assertTrue(
            TtsPlaybackPolicy.shouldRetryIo(
                attempt = 0,
                elapsedMs = 450L,
                isTimeout = false,
                isCancelled = false,
                generationMatches = true,
            ),
        )
        // Boundary 1.5 s still allowed; 1.501 s blocked.
        assertTrue(
            TtsPlaybackPolicy.shouldRetryIo(
                attempt = 0,
                elapsedMs = 1_500L,
                isTimeout = false,
                isCancelled = false,
                generationMatches = true,
            ),
        )
        assertFalse(
            TtsPlaybackPolicy.shouldRetryIo(
                attempt = 0,
                elapsedMs = 1_501L,
                isTimeout = false,
                isCancelled = false,
                generationMatches = true,
            ),
        )
        // Timeout must NEVER retry (avoid doubling 4.5 s hang).
        assertFalse(
            TtsPlaybackPolicy.shouldRetryIo(
                attempt = 0,
                elapsedMs = 300L,
                isTimeout = true,
                isCancelled = false,
                generationMatches = true,
            ),
        )
        // Exhausted retries / cancelled / stale generation never retry.
        assertFalse(TtsPlaybackPolicy.shouldRetryIo(1, 200L, false, false, true))
        assertFalse(TtsPlaybackPolicy.shouldRetryIo(0, 200L, false, true, true))
        assertFalse(TtsPlaybackPolicy.shouldRetryIo(0, 200L, false, false, false))
    }

    @Test
    fun `post-synthesis staleness and local fallback gates protect against stale or preempted speech`() {
        assertFalse(TtsPlaybackPolicy.isStaleAfterSynthesis(6_000L))
        assertTrue(TtsPlaybackPolicy.isStaleAfterSynthesis(6_001L))

        // Timeout at 4.5 s or blank key at 0 ms falls back while still within 6 s validity window.
        assertTrue(
            TtsPlaybackPolicy.shouldFallbackToLocal(
                onlineSucceeded = false,
                isCancelled = false,
                generationMatches = true,
                elapsedMs = 4_550L,
            ),
        )
        assertTrue(
            TtsPlaybackPolicy.shouldFallbackToLocal(
                onlineSucceeded = false,
                isCancelled = false,
                generationMatches = true,
                elapsedMs = 0L,
            ),
        )
        // Online success never falls back.
        assertFalse(
            TtsPlaybackPolicy.shouldFallbackToLocal(
                onlineSucceeded = true,
                isCancelled = false,
                generationMatches = true,
                elapsedMs = 500L,
            ),
        )
        // Preemption / stop() cancellation NEVER triggers offline fallback.
        assertFalse(
            TtsPlaybackPolicy.shouldFallbackToLocal(
                onlineSucceeded = false,
                isCancelled = true,
                generationMatches = true,
                elapsedMs = 100L,
            ),
        )
        assertFalse(
            TtsPlaybackPolicy.shouldFallbackToLocal(
                onlineSucceeded = false,
                isCancelled = false,
                generationMatches = false,
                elapsedMs = 100L,
            ),
        )
        // Expired total age (> 6 s) silently drops without fallback.
        assertFalse(
            TtsPlaybackPolicy.shouldFallbackToLocal(
                onlineSucceeded = false,
                isCancelled = false,
                generationMatches = true,
                elapsedMs = 6_050L,
            ),
        )
    }

    @Test
    fun `TtsHttpTimingListener records stage timings, connection reuse, and sanitized reqId`() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .addHeader("x-request-id", "req_12345-abc!@#secret space")
                    .setBody("""{"ok":true}"""),
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .addHeader("x-mimo-request-id", "req-reused-02")
                    .setBody("""{"ok":true}"""),
            )

            val client = OkHttpClient.Builder()
                .callTimeout(2, TimeUnit.SECONDS)
                .eventListenerFactory { call ->
                    TtsHttpTimingListener(call.request().tag(TtsHttpTimingTag::class.java))
                }
                .build()

            val tag1 = TtsHttpTimingTag()
            val req1 = Request.Builder()
                .url(server.url("/v1/chat/completions"))
                .tag(TtsHttpTimingTag::class.java, tag1)
                .build()
            client.newCall(req1).execute().use { resp ->
                assertEquals(200, resp.code)
                assertNotNull(resp.body?.string())
            }
            val m1 = tag1.metrics
            assertNotNull(m1.totalMs)
            assertNotNull(m1.ttfbMs)
            assertFalse(m1.reused)
            assertEquals(1, m1.connects)
            assertEquals("req_12345-abcsecretspace", m1.reqId)
            val trace1 = m1.formatTrace(status = 200)
            assertTrue(trace1.contains("status=200"))
            assertTrue(trace1.contains("reused=false"))
            assertTrue(trace1.contains("connects=1"))
            assertTrue(trace1.contains("reqId=req_12345-abcsecretspace"))

            // Second call reuses the pooled keep-alive connection.
            val tag2 = TtsHttpTimingTag()
            val req2 = Request.Builder()
                .url(server.url("/v1/chat/completions"))
                .tag(TtsHttpTimingTag::class.java, tag2)
                .build()
            client.newCall(req2).execute().use { resp ->
                assertEquals(200, resp.code)
                assertNotNull(resp.body?.string())
            }
            val m2 = tag2.metrics
            assertTrue(m2.reused)
            assertEquals(0, m2.connects)
            assertEquals("req-reused-02", m2.reqId)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `OkHttp callTimeout throws InterruptedIOException recognized as timeout and logs totalMs`() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeadersDelay(600, TimeUnit.MILLISECONDS)
                    .setBody("""{"ok":true}"""),
            )
            val client = OkHttpClient.Builder()
                .callTimeout(120, TimeUnit.MILLISECONDS)
                .eventListenerFactory { call ->
                    TtsHttpTimingListener(call.request().tag(TtsHttpTimingTag::class.java))
                }
                .build()

            val tag = TtsHttpTimingTag()
            val req = Request.Builder()
                .url(server.url("/slow"))
                .tag(TtsHttpTimingTag::class.java, tag)
                .build()
            var caught: Throwable? = null
            try {
                client.newCall(req).execute().use { it.body?.string() }
            } catch (e: IOException) {
                caught = e
            }
            assertNotNull(caught)
            assertTrue(TtsPlaybackPolicy.isTimeoutException(caught!!))
            assertNotNull(tag.metrics.totalMs)
            val trace = tag.metrics.formatTrace(errorName = caught.javaClass.simpleName)
            assertTrue(trace.contains("err="))
            assertTrue(trace.contains("total="))
        } finally {
            server.shutdown()
        }
    }
}
