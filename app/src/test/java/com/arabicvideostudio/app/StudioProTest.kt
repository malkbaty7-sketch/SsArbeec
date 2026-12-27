package com.arabicvideostudio.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioProTest {

    @Test
    fun activeWordRange_highlightsProportionalArabicWords() {
        val text = "مرحباً بكم في الاستوديو"
        val start = activeWordRange(text, 0L, 4000L, 100L)
        val end = activeWordRange(text, 0L, 4000L, 3900L)
        assertNotNull(start)
        assertNotNull(end)
        assertEquals("مرحباً", start!!.word)
        assertEquals("الاستوديو", end!!.word)
        assertNull(activeWordRange("", 0L, 4000L, 1000L))
        assertNull(activeWordRange(text, 4000L, 4000L, 4000L))
    }

    @Test
    fun colorGradeMatrix_isValid4x4AndAppliesToScenes() {
        val p = VideoProject(
            title = "اختبار ألوان",
            scenes = listOf(Scene(title = "مشهد 1"), Scene(title = "مشهد 2"))
        )
        val graded = applyColorGradeToScenes(p, "yemeni_gold")
        assertEquals("yemeni_gold", graded.colorGradePreset)
        assertTrue(graded.scenes.all { it.contrast > 1.0f && it.saturation > 1.0f })

        val mat = colorGradeMatrix4x4(colorGradeById("noir"))
        assertEquals(16, mat.size)
        assertTrue(mat.all { it.isFinite() })
    }

    @Test
    fun generateYouTubeChapters_alwaysStartsAtZero() {
        val p = VideoProject(
            title = "حلقة",
            scenes = listOf(
                Scene(title = "البداية", duration = 15),
                Scene(title = "الذروة", duration = 65),
                Scene(title = "النهاية", duration = 30)
            )
        )
        val chapters = generateYouTubeChapters(p)
        val lines = chapters.lines()
        assertEquals(3, lines.size)
        assertTrue(lines[0].startsWith("00:00 البداية"))
        assertTrue(lines[1].startsWith("00:15 الذروة"))
        assertTrue(lines[2].startsWith("01:20 النهاية"))
    }

    @Test
    fun safeZoneForProject_warnsForVerticalBottomSubtitle() {
        val p = VideoProject(
            title = "شورتس",
            platform = "Shorts 9:16",
            subtitlePosition = "bottom",
            watermarkUri = "content://logo",
            watermarkPosition = "bottom_end"
        )
        val zone = safeZoneForProject(p)
        assertTrue(zone.isVertical)
        assertNotNull(zone.subtitleDangerWarningAr)
        assertNotNull(zone.watermarkDangerWarningAr)
    }

    @Test
    fun computeNormalizationGain_boostsQuietAndTamesLoudAudio() {
        val quiet = FloatArray(20) { 0.05f }
        val loud = FloatArray(20) { 0.70f }
        val boost = computeNormalizationGain(quiet, currentVolume = 1f, targetRms = 0.20f)
        val tame = computeNormalizationGain(loud, currentVolume = 1f, targetRms = 0.20f)
        assertTrue("Expected boost > 1, got ${boost.suggestedGain}", boost.suggestedGain > 1f)
        assertTrue("Expected tame < 1, got ${tame.suggestedGain}", tame.suggestedGain < 1f)
    }

    @Test
    fun proceduralSfx_and_wavEncoder_produceValidRiffHeaders() {
        ProceduralSfxKind.entries.forEach { kind ->
            val samples = synthesizeSfxSamples(kind, 44100)
            assertTrue(samples.isNotEmpty())
            val wav = encodeMonoWav(samples, 44100)
            assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
            assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
            assertEquals(44 + samples.size * 2, wav.size)
        }
        val raw = shortArrayOf(1000, -1000, 4000, -4000)
        val dsp = applyQuickDspToSamples(raw, enhanced = true)
        assertEquals(raw.size, dsp.size)
        assertTrue(dsp[0] != raw[0])
    }

    @Test
    fun splitSceneAtSecond_splitsCleanlyAndPreservesTotalDuration() {
        val p = VideoProject(
            title = "قص",
            scenes = listOf(Scene(title = "المشهد الأول", duration = 10))
        )
        val (split, newIdx) = splitSceneAtSecond(p, targetSec = 4)
        assertEquals(1, newIdx)
        assertEquals(2, split.scenes.size)
        assertEquals(4, split.scenes[0].duration)
        assertEquals(6, split.scenes[1].duration)
        assertTrue(split.scenes[0].id != split.scenes[1].id)
    }

    @Test
    fun repurposeProjectPlatform_rewrapsForVerticalWithoutMutatingSource() {
        val src = VideoProject(
            title = "وثائقي طويل",
            platform = "YouTube 16:9",
            subtitlesSrt = "1\n00:00:00,000 --> 00:00:04,000\nهذا نص ترجمة عربي طويل يحتاج إعادة تقسيم للعرض العمودي السريع",
            scenes = listOf(Scene(title = "مشهد 1", duration = 8))
        )
        val vertical = repurposeProjectPlatform(src, "Shorts 9:16")
        assertTrue(vertical.id != src.id)
        assertEquals("Shorts 9:16", vertical.platform)
        assertEquals("karaoke", vertical.subtitleStyleMode)
        assertEquals("center", vertical.subtitlePosition)
        assertEquals("YouTube 16:9", src.platform) // original untouched
        assertTrue(vertical.subtitlesSrt.contains('\n'))
    }

    @Test
    fun seriesBible_detectsDuplicateTopicsAndRoundTripsJson() {
        val dups = detectSimilarEpisodeTopics(
            "أسرار تاريخ صنعاء القديمة",
            listOf("تاريخ صنعاء القديمة وأسرارها", "رحلة إلى سقطرى الساحرة")
        )
        assertTrue(dups.isNotEmpty())

        val series = SeriesProfile(
            name = "حكايات يمنية",
            nextEpisodeNumber = 3,
            colorGradePreset = "yemeni_gold",
            characters = listOf(SeriesCharacter(name = "الراوي الحكيم", voicePreset = "wise_elder"))
        )
        val parsed = parseSeriesList(serializeSeriesList(listOf(series)))
        assertEquals(1, parsed.size)
        assertEquals("حكايات يمنية", parsed.first().name)
        assertEquals("الراوي الحكيم", parsed.first().characters.first().name)
    }

    @Test
    fun portableBundle_verifiesSha256AndAssignsFreshUuids() {
        val src = VideoProject(
            title = "حزمة قابلة للنقل",
            subtitleStyleMode = "karaoke",
            colorGradePreset = "doc_cool",
            introSlateEnabled = true,
            outroSlateEnabled = true,
            scenes = listOf(Scene(title = "مشهد 1", duration = 7))
        )
        val json = exportPortableProjectBundle(src)
        val imported = importPortableProjectBundle(json).getOrThrow()
        assertTrue(imported.verifiedChecksum)
        assertTrue(imported.project.id != src.id)
        assertEquals("karaoke", imported.project.subtitleStyleMode)
        assertEquals("doc_cool", imported.project.colorGradePreset)
        assertTrue(imported.project.introSlateEnabled)
        assertTrue(imported.project.outroSlateEnabled)
        assertTrue(imported.chapters.startsWith("00:00"))
        assertFalse(importPortableProjectBundle("{bad json").isSuccess)
    }

    @Test
    fun sceneTimelineHelpers_and_appendSfxSegment_workAccurately() {
        val scenes = listOf(
            Scene(id = "s1", title = "م1", duration = 5),
            Scene(id = "s2", title = "م2", duration = 8),
            Scene(id = "s3", title = "م3", duration = 4)
        )
        assertEquals(0, sceneStartSecAt(scenes, 0))
        assertEquals(5, sceneStartSecAt(scenes, 1))
        assertEquals(13, sceneStartSecAt(scenes, 2))
        assertEquals(0, sceneIndexAtMs(scenes, 0L))
        assertEquals(0, sceneIndexAtMs(scenes, 4999L))
        assertEquals(1, sceneIndexAtMs(scenes, 5000L))
        assertEquals(2, sceneIndexAtMs(scenes, 15000L))
        assertEquals(2, sceneIndexAtMs(scenes, 99999L))

        val base = VideoProject(title = "تجربة مؤثر", scenes = scenes)
        val updated = appendSfxSegmentToProject(
            project = base,
            kind = ProceduralSfxKind.CHIME,
            sfxUri = "file:///data/sfx/chime.wav",
            offsetSec = 5f,
            sceneId = "s2"
        )
        val segments = parseVoiceSegments(updated.voiceSegmentsJson)
        assertEquals(1, segments.size)
        assertEquals("s2", segments.first().sceneId)
        assertEquals(5f, segments.first().offsetSec)
        assertEquals("file:///data/sfx/chime.wav", segments.first().uri)
        assertEquals("sfx_chime", segments.first().presetId)
    }
}
