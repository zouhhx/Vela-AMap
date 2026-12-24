package com.zouhu.speedlimit.data.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceConfigTest {

    @Test
    fun normalizesSourceModeAndMimoVoiceSafely() {
        assertEquals(VoiceConfig.SOURCE_COMPACT, VoiceConfig.normalizeSource(null))
        assertEquals(VoiceConfig.SOURCE_COMPACT, VoiceConfig.normalizeSource("unknown"))
        assertEquals(VoiceConfig.SOURCE_BAIDU_NATIVE, VoiceConfig.normalizeSource("BAIDU_NATIVE"))

        assertEquals(VoiceConfig.BAIDU_MODE_DETAILED, VoiceConfig.normalizeBaiduMode(null))
        assertEquals(VoiceConfig.BAIDU_MODE_CONCISE, VoiceConfig.normalizeBaiduMode("concise"))
        assertEquals(VoiceConfig.BAIDU_MODE_WARNING, VoiceConfig.normalizeBaiduMode("warning"))
        assertEquals(VoiceConfig.BAIDU_MODE_MUTE, VoiceConfig.normalizeBaiduMode("mute"))

        assertEquals(VoiceConfig.MIMO_VOICE_DEFAULT, VoiceConfig.normalizeMimoVoice(null))
        assertEquals(VoiceConfig.MIMO_VOICE_DEFAULT, VoiceConfig.normalizeMimoVoice("invalid_voice"))
        assertEquals(VoiceConfig.MIMO_VOICE_BINGTANG, VoiceConfig.normalizeMimoVoice("冰糖"))
        assertEquals(VoiceConfig.MIMO_VOICE_MOLI, VoiceConfig.normalizeMimoVoice("茉莉"))
        assertEquals(VoiceConfig.MIMO_VOICE_SUDA, VoiceConfig.normalizeMimoVoice("苏打"))
        assertEquals(VoiceConfig.MIMO_VOICE_BAIHUA, VoiceConfig.normalizeMimoVoice("白桦"))
    }

    @Test
    fun effectiveBaiduSdkVoiceModeSilencesSdkWhenDisabledOrCompact() {
        assertEquals(
            VoiceConfig.SDK_VOICE_MODE_QUIET,
            VoiceConfig.effectiveBaiduSdkVoiceMode(false, VoiceConfig.SOURCE_BAIDU_NATIVE, VoiceConfig.BAIDU_MODE_DETAILED),
        )
        assertEquals(
            VoiceConfig.SDK_VOICE_MODE_QUIET,
            VoiceConfig.effectiveBaiduSdkVoiceMode(true, VoiceConfig.SOURCE_COMPACT, VoiceConfig.BAIDU_MODE_DETAILED),
        )
        assertEquals(
            VoiceConfig.SDK_VOICE_MODE_NOVICE,
            VoiceConfig.effectiveBaiduSdkVoiceMode(true, VoiceConfig.SOURCE_BAIDU_NATIVE, VoiceConfig.BAIDU_MODE_DETAILED),
        )
        assertEquals(
            VoiceConfig.SDK_VOICE_MODE_VETERAN,
            VoiceConfig.effectiveBaiduSdkVoiceMode(true, VoiceConfig.SOURCE_BAIDU_NATIVE, VoiceConfig.BAIDU_MODE_CONCISE),
        )
        assertEquals(
            VoiceConfig.SDK_VOICE_MODE_JUST_WARNING,
            VoiceConfig.effectiveBaiduSdkVoiceMode(true, VoiceConfig.SOURCE_BAIDU_NATIVE, VoiceConfig.BAIDU_MODE_WARNING),
        )
        assertEquals(
            VoiceConfig.SDK_VOICE_MODE_QUIET,
            VoiceConfig.effectiveBaiduSdkVoiceMode(true, VoiceConfig.SOURCE_BAIDU_NATIVE, VoiceConfig.BAIDU_MODE_MUTE),
        )
    }

    @Test
    fun sanitizerStripsPolyphonicPinyinWithoutDamagingHighwayCodes() {
        val r1 = BaiduTtsTextSanitizer.sanitize("前方500米右转进入重(chong2)庆路，经过银行（hang2），前往甪(lu4)直")
        assertEquals("前方500米右转进入重庆路，经过银行，前往甪直", r1.text)
        assertFalse(r1.playBeep)
        assertEquals(listOf("“重”读 chóng", "“行”读 háng", "“甪”读 lù"), r1.pronunciationHints)

        val r2 = BaiduTtsTextSanitizer.sanitize("前方进入沪渝高速(G50)（东向）")
        assertEquals("前方进入沪渝高速(G50)（东向）", r2.text)
        assertFalse(r2.playBeep)
        assertTrue(r2.pronunciationHints.isEmpty())
    }

    @Test
    fun sanitizerHandlesBaiduInternalSoundTokens() {
        val pureDing = BaiduTtsTextSanitizer.sanitize("叮")
        assertEquals("", pureDing.text)
        assertTrue(pureDing.playBeep)

        val pureOverspeed = BaiduTtsTextSanitizer.sanitize("当当")
        assertEquals("", pureOverspeed.text)
        assertTrue(pureOverspeed.playBeep)

        val prefixed = BaiduTtsTextSanitizer.sanitize("叮，前方有测速拍照，限速80")
        assertEquals("前方有测速拍照，限速80", prefixed.text)
        assertTrue(prefixed.playBeep)

        val trailing = BaiduTtsTextSanitizer.sanitize("您已超速，当当")
        assertEquals("您已超速", trailing.text)
        assertTrue(trailing.playBeep)

        // Real place name starting with "叮" must NOT be stripped.
        val realWord = BaiduTtsTextSanitizer.sanitize("叮咚买菜附近右转")
        assertEquals("叮咚买菜附近右转", realWord.text)
        assertFalse(realWord.playBeep)
    }
}
