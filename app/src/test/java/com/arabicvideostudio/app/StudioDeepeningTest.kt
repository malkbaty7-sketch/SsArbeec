package com.arabicvideostudio.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioDeepeningTest {

    @Test
    fun sfxSegmentsOf_and_removeLastSfxSegment_preserveVoiceTakes() {
        val mixedSegments = listOf(
            VoiceSegment(id = "v1", title = "راوي 1", uri = "content://voice/1", offsetSec = 0f, presetId = "documentary"),
            VoiceSegment(id = "x1", title = "مؤثر: اندفاع", uri = "file:///sfx/whoosh.wav", offsetSec = 3f, presetId = "sfx_whoosh"),
            VoiceSegment(id = "x2", title = "مؤثر: جرس", uri = "file:///sfx/chime.wav", offsetSec = 9f, presetId = "sfx_chime")
        )
        val p = VideoProject(
            title = "اختبار مؤثرات",
            voiceSegmentsJson = serializeVoiceSegments(mixedSegments)
        )
        assertEquals(2, sfxSegmentsOf(p).size)

        val (afterRemove, removed) = removeLastSfxSegment(p)
        assertNotNull(removed)
        assertEquals("x2", removed!!.id)
        assertEquals(1, sfxSegmentsOf(afterRemove).size)
        assertEquals(2, parseVoiceSegments(afterRemove.voiceSegmentsJson).size)
        assertEquals("v1", parseVoiceSegments(afterRemove.voiceSegmentsJson).first().id)

        val (afterTwo, _) = removeLastSfxSegment(afterRemove)
        val (afterNone, noneRemoved) = removeLastSfxSegment(afterTwo)
        assertNull(noneRemoved)
        assertEquals(1, parseVoiceSegments(afterNone.voiceSegmentsJson).size)
    }

    @Test
    fun computeStudioReadiness_detectsSafeZoneDuckingAndSrtIssues() {
        val rawProject = VideoProject(
            title = "مشروع غير مصقول",
            platform = "Shorts 9:16",
            subtitlePosition = "bottom",
            watermarkUri = "content://logo",
            watermarkPosition = "bottom_end",
            narrationAudioUri = "content://voice/main",
            musicAudioUri = "content://music/bg",
            ducking = false,
            smartSidechainDuck = false,
            subtitlesSrt = "1\n00:00:00,000 --> 00:00:04,000\nهذا نص ترجمة عربي طويل جدا جدا جدا جدا جدا جدا جدا يتجاوز الحد المسموح\n\n2\n00:00:03,000 --> 00:00:06,000\nسطر متداخل",
            scenes = listOf(Scene(title = "مشهد 1", duration = 8, imageUri = "content://img/1"))
        )
        val before = computeStudioReadiness(rawProject)
        assertEquals(4, before.pillars.size)
        assertTrue("Expected autoFixCount >= 3, got ${before.autoFixCount}", before.autoFixCount >= 3)
        assertTrue(before.needsColorGradeSuggestion)

        val polished = applyStudioAutoPolish(rawProject)
        assertTrue(polished.changed)
        assertTrue(polished.project.ducking)
        assertTrue(polished.project.smartSidechainDuck)
        assertEquals("center", polished.project.subtitlePosition)
        assertEquals("top_start", polished.project.watermarkPosition)
        assertEquals(polished.fixesAppliedAr.size, polished.fixesAppliedEn.size)

        val after = computeStudioReadiness(polished.project)
        assertTrue("Score should improve: ${before.overallScore} -> ${after.overallScore}", after.overallScore > before.overallScore)
        assertEquals(0, after.autoFixCount)
    }

    @Test
    fun applyStudioAutoPolish_isNoOpForAlreadyHealthyProject() {
        val healthy = VideoProject(
            title = "مشروع متماسك",
            platform = "YouTube 16:9",
            colorGradePreset = "yemeni_gold",
            narrationAudioUri = "content://voice",
            musicAudioUri = "content://music",
            ducking = true,
            smartSidechainDuck = true,
            subtitleFontId = "cairo",
            scenes = listOf(Scene(title = "مشهد 1", duration = 6, imageUri = "content://img/1", contrast = 1.08f))
        )
        val res = applyStudioAutoPolish(healthy)
        assertFalse(res.changed)
        assertEquals(0, res.fixesAppliedAr.size)
    }

    @Test
    fun liveSlatePhaseAtMs_handlesIntroOutroAndShortVideos() {
        val p = VideoProject(
            title = "تجربة شرائح",
            introSlateEnabled = true,
            outroSlateEnabled = true
        )
        assertEquals("intro", liveSlatePhaseAtMs(p, 0L, 10_000L))
        assertEquals("intro", liveSlatePhaseAtMs(p, 1_500L, 10_000L))
        assertNull(liveSlatePhaseAtMs(p, 5_000L, 10_000L))
        assertEquals("outro", liveSlatePhaseAtMs(p, 8_500L, 10_000L))
        assertNull(liveSlatePhaseAtMs(p.copy(introSlateEnabled = false, outroSlateEnabled = false), 0L, 10_000L))
        assertNull(liveSlatePhaseAtMs(p, 0L, 0L))
    }

    @Test
    fun generatePublishKit_includesTitleExcerptChaptersAndHashtags() {
        val p = VideoProject(
            title = "أسرار سقطرى",
            platform = "Shorts 9:16",
            style = "وثائقي سينمائي",
            narration = "رحلة سريعة إلى جزيرة سقطرى الساحرة بين أشجار دم الأخوين.",
            scenes = listOf(
                Scene(title = "الوصول", duration = 8),
                Scene(title = "الغروب", duration = 7)
            )
        )
        val kit = generatePublishKit(p)
        assertTrue(kit.contains("أسرار سقطرى"))
        assertTrue(kit.contains("00:00 الوصول"))
        assertTrue(kit.contains("00:08 الغروب"))
        assertTrue(kit.contains("#شورتس"))
        assertTrue(kit.contains("#وثائقي_سينمائي"))
    }

    @Test
    fun seriesCharacterHelpers_addDeduplicateAndRemove() {
        val s = SeriesProfile(name = "حكايات", characters = listOf(SeriesCharacter(id = "c1", name = "الراوي")))
        val s2 = addCharacterToSeries(s, SeriesCharacter(id = "c2", name = "الحكيم"))
        assertEquals(2, s2.characters.size)
        val sDup = addCharacterToSeries(s2, SeriesCharacter(id = "c3", name = "الحكيم"))
        assertEquals(2, sDup.characters.size)
        val sRemoved = removeCharacterFromSeries(sDup, "c1")
        assertEquals(1, sRemoved.characters.size)
        assertEquals("الحكيم", sRemoved.characters.first().name)
    }

    @Test
    fun generateSrtFromProject_producesValidAuditCleanSrt() {
        val p = VideoProject(
            title = "تجربة توليد ترجمة",
            platform = "YouTube 16:9",
            narration = "مرحباً بكم في هذا الفيديو الجديد. سنستعرض اليوم أدوات الاستوديو.",
            scenes = listOf(
                Scene(title = "مقدمة", duration = 6),
                Scene(title = "شرح", duration = 6)
            )
        )
        val srt = generateSrtFromProject(p)
        assertTrue(srt.contains("00:00:00,000 -->"))
        val (cues, _) = parseSrt(srt)
        assertEquals(2, cues.size)
        val audit = auditSubtitles(srt)
        assertEquals(0, audit.overlapCount)
    }
}
