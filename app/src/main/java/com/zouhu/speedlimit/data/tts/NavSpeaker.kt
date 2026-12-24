package com.zouhu.speedlimit.data.tts

/**
 * The speech sink used by the navigation voice path. Implemented by [TtsPlayer] in
 * production and by fakes in tests; kept separate so the voice trigger can live outside
 * the Activity (VA-F03).
 */
interface NavSpeaker {
    suspend fun speak(
        text: String,
        enabled: Boolean,
        styleHints: List<String> = emptyList(),
    )

    /**
     * Synthesize and play [text], suspending until playback finishes or is stopped.
     * Used by compact and native TTS dispatchers so consecutive cues finish cleanly.
     */
    suspend fun speakAndWait(
        text: String,
        enabled: Boolean,
        styleHints: List<String> = emptyList(),
    ): Boolean {
        speak(text, enabled, styleHints)
        return enabled && text.isNotBlank()
    }

    fun stop()
}
