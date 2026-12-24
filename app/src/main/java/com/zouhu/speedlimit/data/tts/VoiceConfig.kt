package com.zouhu.speedlimit.data.tts

/**
 * Navigation voice configuration values & pure text sanitization for Baidu native TTS.
 *
 * Kept free of Android and Baidu SDK imports so all normalization, mapping, and
 * sanitization rules can be covered by fast JVM unit tests.
 */
object VoiceConfig {
    /** Existing compact self-built `NavVoiceText` cues (default). */
    const val SOURCE_COMPACT = "compact"

    /** Baidu `carnavi:9.0.2` native guidance text via `IBNOuterTTSPlayerCallback`. */
    const val SOURCE_BAIDU_NATIVE = "baidu_native"

    val VALID_SOURCES = setOf(SOURCE_COMPACT, SOURCE_BAIDU_NATIVE)

    /** Baidu `IBNOuterSettingParams.VoiceMode` equivalents. */
    const val BAIDU_MODE_DETAILED = "detailed"
    const val BAIDU_MODE_CONCISE = "concise"
    const val BAIDU_MODE_WARNING = "warning"
    const val BAIDU_MODE_MUTE = "mute"

    val VALID_BAIDU_MODES = setOf(
        BAIDU_MODE_DETAILED,
        BAIDU_MODE_CONCISE,
        BAIDU_MODE_WARNING,
        BAIDU_MODE_MUTE,
    )

    // Exact numeric values of `IBNOuterSettingParams.VoiceMode` in carnavi:9.0.2.
    const val SDK_VOICE_MODE_VETERAN = 0
    const val SDK_VOICE_MODE_NOVICE = 1
    const val SDK_VOICE_MODE_QUIET = 2
    const val SDK_VOICE_MODE_JUST_WARNING = 3

    /** Official Xiaomi MiMo-V2.5-TTS preset Voice IDs (`audio.voice`). */
    const val MIMO_VOICE_DEFAULT = "mimo_default"
    const val MIMO_VOICE_BINGTANG = "冰糖"
    const val MIMO_VOICE_MOLI = "茉莉"
    const val MIMO_VOICE_SUDA = "苏打"
    const val MIMO_VOICE_BAIHUA = "白桦"

    data class VoiceOption(val id: String, val label: String)

    val MIMO_VOICE_OPTIONS: List<VoiceOption> = listOf(
        VoiceOption(MIMO_VOICE_DEFAULT, "默认"),
        VoiceOption(MIMO_VOICE_BINGTANG, "冰糖"),
        VoiceOption(MIMO_VOICE_MOLI, "茉莉"),
        VoiceOption(MIMO_VOICE_SUDA, "苏打"),
        VoiceOption(MIMO_VOICE_BAIHUA, "白桦"),
    )

    val VALID_MIMO_VOICES: Set<String> = MIMO_VOICE_OPTIONS.map { it.id }.toSet()

    fun normalizeSource(raw: String?): String = when (raw?.trim()?.lowercase()) {
        SOURCE_BAIDU_NATIVE -> SOURCE_BAIDU_NATIVE
        else -> SOURCE_COMPACT
    }

    fun normalizeBaiduMode(raw: String?): String = when (raw?.trim()?.lowercase()) {
        BAIDU_MODE_CONCISE -> BAIDU_MODE_CONCISE
        BAIDU_MODE_WARNING -> BAIDU_MODE_WARNING
        BAIDU_MODE_MUTE -> BAIDU_MODE_MUTE
        else -> BAIDU_MODE_DETAILED
    }

    fun normalizeMimoVoice(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        return if (trimmed in VALID_MIMO_VOICES) trimmed else MIMO_VOICE_DEFAULT
    }

    /**
     * Resolve the effective `IBNOuterSettingParams.VoiceMode` integer to apply to Baidu SDK.
     *
     * Whenever TTS is disabled or the user selected compact mode (`NavVoiceText`), the SDK
     * is silenced (`QUITE = 2`) so both sources never speak simultaneously.
     */
    fun effectiveBaiduSdkVoiceMode(
        ttsEnabled: Boolean,
        source: String,
        baiduMode: String,
    ): Int {
        if (!ttsEnabled || normalizeSource(source) != SOURCE_BAIDU_NATIVE) {
            return SDK_VOICE_MODE_QUIET
        }
        return when (normalizeBaiduMode(baiduMode)) {
            BAIDU_MODE_DETAILED -> SDK_VOICE_MODE_NOVICE
            BAIDU_MODE_CONCISE -> SDK_VOICE_MODE_VETERAN
            BAIDU_MODE_WARNING -> SDK_VOICE_MODE_JUST_WARNING
            BAIDU_MODE_MUTE -> SDK_VOICE_MODE_QUIET
            else -> SDK_VOICE_MODE_NOVICE
        }
    }
}

/** Result of cleaning one raw native TTS string. */
data class SanitizedBaiduTts(
    val text: String,
    val playBeep: Boolean,
    val pronunciationHints: List<String> = emptyList(),
)

/**
 * Cleans raw strings delivered by navigation SDK native TTS callbacks.
 *
 * Bytecode findings addressed here:
 *  1. Extract lowercase inline pinyin annotations such as `重庆(chong2)` / `银行（hang2）` /
 *     `甪(lu4)直` into tone-marked pronunciation hints for the MiMo `user` style instruction
 *     before stripping the bracketed pinyin from spoken text, without touching highway codes
 *     like `(G50)`.
 *  2. Strip internal chime placeholder tokens (`叮`, `嘀嘀嘀`, `嗒嗒嗒`, `当当`, `嘀咕`,
 *     `吁吁吁`) from spoken text and flag `playBeep = true` so pure chime prompts do not
 *     make MiMo speak the literal character "叮".
 */
object BaiduTtsTextSanitizer {
    private val POLYPHONIC_PINYIN = Regex("[(（\\[]\\s*([a-z]{1,8})([1-5]?)\\s*[)）\\]]")
    private val CONTROL_CHARS = Regex("[\\r\\n\\t]+")
    private val MULTI_SPACE = Regex("\\s{2,}")
    private val LEADING_PUNCT = Regex("^[\\s,，。、!！;；:：·\\-]+")

    // Exact placeholder tokens declared in native TTS chimes, ordered longest-first.
    private val SOUND_TOKENS = listOf(
        "嘀嘀嘀",
        "嗒嗒嗒",
        "吁吁吁",
        "当当",
        "嘀咕",
        "叮",
    )

    private val TONE_MARKS = mapOf(
        'a' to charArrayOf('ā', 'á', 'ǎ', 'à'),
        'e' to charArrayOf('ē', 'é', 'ě', 'è'),
        'i' to charArrayOf('ī', 'í', 'ǐ', 'ì'),
        'o' to charArrayOf('ō', 'ó', 'ǒ', 'ò'),
        'u' to charArrayOf('ū', 'ú', 'ǔ', 'ù'),
        'ü' to charArrayOf('ǖ', 'ǘ', 'ǚ', 'ǜ'),
    )

    internal fun formatToneMarkedPinyin(syllable: String, toneDigit: String): String {
        val base = syllable.lowercase().replace("v", "ü")
        val tone = toneDigit.toIntOrNull()
        if (tone == null || tone !in 1..4) return base
        val idx = when {
            base.contains('a') -> base.indexOf('a')
            base.contains('e') -> base.indexOf('e')
            base.contains("ou") -> base.indexOf('o')
            else -> base.indexOfLast { it in "iouü" }
        }
        if (idx < 0) return base
        val marked = TONE_MARKS[base[idx]]?.get(tone - 1) ?: return base
        return base.substring(0, idx) + marked + base.substring(idx + 1)
    }

    private fun extractPronunciationHints(text: String): List<String> {
        val hints = LinkedHashSet<String>()
        for (match in POLYPHONIC_PINYIN.findAll(text)) {
            val startIdx = match.range.first
            val prevChar = if (startIdx > 0) text[startIdx - 1] else null
            if (prevChar == null || prevChar !in '\u4E00'..'\u9FFF') continue
            val syllable = match.groupValues[1]
            val toneDigit = match.groupValues[2]
            val marked = formatToneMarkedPinyin(syllable, toneDigit)
            if (marked.isNotBlank()) {
                hints += "“$prevChar”读 $marked"
            }
        }
        return hints.toList()
    }

    fun sanitize(raw: String?): SanitizedBaiduTts {
        if (raw.isNullOrBlank()) return SanitizedBaiduTts("", playBeep = false)
        var text = raw.replace(CONTROL_CHARS, " ").trim()
        var playBeep = false

        // Strip one or more leading internal chime tokens (e.g. "叮，前方有测速拍照" or "当当").
        while (true) {
            val matched = SOUND_TOKENS.firstOrNull { text.startsWith(it) } ?: break
            val rest = text.removePrefix(matched)
            // Only treat a token as a sound marker when it stands alone or is followed by
            // whitespace/punctuation/another token, avoiding false matches inside real words.
            val boundary = rest.isEmpty() ||
                LEADING_PUNCT.containsMatchIn(rest) ||
                SOUND_TOKENS.any { rest.startsWith(it) }
            if (!boundary) break
            playBeep = true
            text = rest.replaceFirst(LEADING_PUNCT, "").trim()
        }

        // Strip trailing standalone chime token (rare, e.g. "超速提醒，当当").
        for (token in SOUND_TOKENS) {
            if (text.endsWith(token) && text.length > token.length) {
                val before = text.substring(0, text.length - token.length)
                if (before.last().let { it.isWhitespace() || it in ",，。、!！;；" }) {
                    playBeep = true
                    text = before.trimEnd { it.isWhitespace() || it in ",，。、!！;；" }
                    break
                }
            }
        }

        val hints = extractPronunciationHints(text)
        text = POLYPHONIC_PINYIN.replace(text, "")
            .replace(MULTI_SPACE, " ")
            .trim()

        if (text.length > 500) {
            text = text.take(500)
        }
        return SanitizedBaiduTts(
            text = text,
            playBeep = playBeep,
            pronunciationHints = hints,
        )
    }
}
