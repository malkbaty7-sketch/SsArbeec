package com.arabicvideostudio.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class StudioCreatorTest {

    // --- Beat-Sync tests ----------------------------------------------------

    @Test
    fun detectBeatPeaksSec_findsSpacedSpikesAndIgnoresFlatOrNaN() {
        assertTrue(detectBeatPeaksSec(FloatArray(0), 10f).isEmpty())
        assertTrue(detectBeatPeaksSec(FloatArray(20) { 0.05f }, 10f).isEmpty())

        val env = FloatArray(40) { 0.05f }
        env[8] = 0.85f   // ~2.0s
        env[10] = 0.80f  // ~2.5s (too close to 2.0s with 1.5s min gap)
        env[20] = 0.90f  // ~5.0s
        env[32] = 0.92f  // ~8.0s
        env[15] = Float.NaN

        val beats = detectBeatPeaksSec(env, totalDurationSec = 10f, minGapSec = 1.5f)
        assertEquals(3, beats.size)
        assertTrue(beats.all { it.isFinite() })
        assertTrue(beats[1] - beats[0] >= 1.5f)
        assertTrue(beats[2] - beats[1] >= 1.5f)
    }

    @Test
    fun estimateBpm_computes120BpmAndHandlesSparse() {
        assertEquals(0, estimateBpm(emptyList()))
        assertEquals(0, estimateBpm(listOf(1.0f)))
        val beats = listOf(0.5f, 1.0f, 1.5f, 2.0f, 2.5f, 3.0f) // 0.5s gap = 120 BPM
        assertEquals(120, estimateBpm(beats))
    }

    @Test
    fun applyBeatSyncToScenes_snapsDurationsSafely() {
        val scenes = listOf(
            Scene(id = "s1", title = "Intro", duration = 5),
            Scene(id = "s2", title = "Body", duration = 5),
            Scene(id = "s3", title = "Outro", duration = 5)
        )
        val synced = applyBeatSyncToScenes(scenes, listOf(4.0f, 10.0f), minSceneSec = 2, maxSceneSec = 20)
        assertEquals(3, synced.size)
        assertEquals(4, synced[0].duration)
        assertEquals(6, synced[1].duration)
        assertEquals(5, synced[2].duration)
        assertTrue(synced.all { it.duration in 2..20 })
    }

    // --- Timeline Markers & Chapters tests ----------------------------------

    @Test
    fun timelineMarkers_roundTripRepairAndDedupe() {
        var project = VideoProject(id = "p1", title = "Test")
        project = addTimelineMarker(project, 12, "الذروة")
        project = addTimelineMarker(project, 3, "بداية القصة")
        project = addTimelineMarker(project, 12, "ذروة محدثة") // dedupe same second

        val parsed = parseTimelineMarkers(project.timelineMarkersJson)
        assertEquals(2, parsed.size)
        assertEquals(3, parsed[0].timeSec)
        assertEquals(12, parsed[1].timeSec)
        assertEquals("ذروة محدثة", parsed[1].label)

        val removed = removeTimelineMarker(project, parsed.first().id)
        assertEquals(1, parseTimelineMarkers(removed.timelineMarkersJson).size)

        // Corrupted JSON never throws
        val safe = parseTimelineMarkers("[{\"id\":\"x\",\"timeSec\":5,\"label\":\"ok\"")
        assertTrue(safe.size <= 1)
    }

    @Test
    fun mergeBeatsAsMarkers_andSfxOffsets_staySortedAndBounded() {
        val project = VideoProject(id = "p1", title = "Beats")
        val updated = mergeBeatsAsMarkers(project, listOf(2.1f, 2.4f, 6.2f, 11.8f))
        val markers = parseTimelineMarkers(updated.timelineMarkersJson)
        assertEquals(3, markers.size) // 2.1 and 2.4 deduped into 1s window
        val offsets = generateSfxOffsetsFromMarkers(markers)
        assertEquals(listOf(2f, 6f, 12f), offsets)
    }

    @Test
    fun generateYouTubeChapters_mergesMarkersAndGuaranteesZeroStart() {
        val project = VideoProject(
            id = "p1",
            title = "Doc",
            scenes = listOf(
                Scene(id = "s1", title = "افتتاحية", duration = 10),
                Scene(id = "s2", title = "تحليل", duration = 20)
            )
        ).let { addTimelineMarker(it, 15, "نقطة حاسمة") }

        val chapters = generateYouTubeChapters(project)
        val lines = chapters.lines()
        assertTrue(lines.first().startsWith("00:00 "))
        assertTrue(lines.any { it == "00:10 تحليل" })
        assertTrue(lines.any { it == "00:15 نقطة حاسمة" })
    }

    // --- Voice Polish / Denoise DSP tests -----------------------------------

    @Test
    fun applyVoiceEqDsp_allPresetsStayFiniteAndTransformSignal() {
        assertEquals(0, applyVoiceEqDsp(ShortArray(0), 44100, "podcast_warm").size)

        val sr = 44100
        val input = ShortArray(sr / 10) { i ->
            val low = sin(2.0 * PI * 55.0 * i / sr) * 0.35
            val mid = sin(2.0 * PI * 1800.0 * i / sr) * 0.40
            ((low + mid) * 30000.0).toInt().coerceIn(-32767, 32767).toShort()
        }

        val identity = applyVoiceEqDsp(input, sr, "none")
        assertTrue(input.contentEquals(identity))

        listOf("podcast_warm", "radio_clear", "room_clean").forEach { id ->
            val out = applyVoiceEqDsp(input, sr, id)
            assertEquals(input.size, out.size)
            assertFalse(input.contentEquals(out))
            val energy = out.sumOf { abs(it.toInt()) }
            assertTrue("Expected audible output for $id", energy > 1000)
        }
    }

    // --- Lower-Third, Watermark & Thumbnail tests ---------------------------

    @Test
    fun lowerThirdVisibility_andThumbnailDimensions() {
        val base = VideoProject(id = "p1", title = "Demo")
        assertFalse(isLowerThirdVisibleAtMs(base, 1_500L))

        val enabled = base.copy(lowerThirdEnabled = true, lowerThirdTitle = "أحمد")
        assertFalse(isLowerThirdVisibleAtMs(enabled, 100L))
        assertTrue(isLowerThirdVisibleAtMs(enabled, 1_500L))
        assertFalse(isLowerThirdVisibleAtMs(enabled, 7_000L))

        assertEquals(1280 to 720, thumbnailDimensions(isVertical = false))
        assertEquals(720 to 1280, thumbnailDimensions(isVertical = true))
    }

    // --- Backward-Compatible Persistence & Readiness tests ------------------

    @Test
    fun projectSerialization_roundTripsCreatorFieldsAndReadsLegacyJson() {
        val original = VideoProject(
            id = "creator-1",
            title = "حلقة جديدة",
            voiceEqPreset = "radio_clear",
            watermarkText = "@StudioAr",
            lowerThirdEnabled = true,
            lowerThirdTitle = "سارة العلي",
            lowerThirdSubtitle = "مخرجة محتوى",
            timelineMarkersJson = serializeTimelineMarkers(listOf(TimelineMarker("m1", 5, "البداية")))
        )
        val parsed = parseProjects(serializeProjects(listOf(original))).single()
        assertEquals("radio_clear", parsed.voiceEqPreset)
        assertEquals("@StudioAr", parsed.watermarkText)
        assertTrue(parsed.lowerThirdEnabled)
        assertEquals("سارة العلي", parsed.lowerThirdTitle)
        assertEquals("مخرجة محتوى", parsed.lowerThirdSubtitle)
        assertEquals(1, parseTimelineMarkers(parsed.timelineMarkersJson).size)

        // Legacy JSON missing all 6 new keys loads safely with defaults
        val legacy = parseProjects("""[{"id":"old","title":"قديم","scenes":[]}]""").single()
        assertEquals("none", legacy.voiceEqPreset)
        assertEquals("", legacy.watermarkText)
        assertFalse(legacy.lowerThirdEnabled)
        assertEquals("", legacy.lowerThirdTitle)
        assertEquals("", legacy.lowerThirdSubtitle)
        assertTrue(parseTimelineMarkers(legacy.timelineMarkersJson).isEmpty())
    }

    @Test
    fun readinessScore_improvesWithVoiceEqMarkersAndBranding() {
        val plain = VideoProject(
            id = "r1",
            title = "Plain",
            scenes = listOf(Scene(id = "s1", title = "A", duration = 6, imageUri = "content://img/1")),
            narrationAudioUri = "content://audio/1"
        )
        val polished = plain.copy(
            voiceEqPreset = "podcast_warm",
            watermarkText = "@Brand",
            timelineMarkersJson = serializeTimelineMarkers(listOf(TimelineMarker("m1", 3, "Peak")))
        )
        val plainReport = computeStudioReadiness(plain)
        val polishedReport = computeStudioReadiness(polished)
        assertNotEquals(plainReport.overallScore, polishedReport.overallScore)
        assertTrue(polishedReport.overallScore > plainReport.overallScore)
    }
}
