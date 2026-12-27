package com.arabicvideostudio.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioUpgradeTest {

    @Test
    fun computeWaveformPeaks_handlesEmptyNaNAndNormalizes() {
        assertTrue(computeWaveformPeaks(FloatArray(0), 10).isEmpty())
        val raw = floatArrayOf(0f, Float.NaN, 0.5f, 1.0f, 0.25f, 0f)
        val peaks = computeWaveformPeaks(raw, bars = 6)
        assertEquals(6, peaks.size)
        assertEquals(1f, peaks[3], 0.01f)
        assertTrue(peaks.all { it in 0.05f..1f })
    }

    @Test
    fun computeDuckingEnvelope_ducksDuringSpeechAndReleasesInSilence() {
        val rms = floatArrayOf(0f, 0f, 0.8f, 0.9f, 0.85f, 0f, 0f, 0f, 0f, 0f)
        val env = computeDuckingEnvelope(
            narrationRms = rms,
            duckedGain = 0.25f,
            speechThreshold = 0.2f,
            attackMs = 100,
            releaseMs = 200,
            windowMs = 100
        )
        assertEquals(rms.size, env.size)
        assertEquals(1f, env[0], 0.01f)
        // During loud speech it must duck significantly
        assertTrue("Expected ducked gain during speech, got ${env[3]}", env[3] < 0.5f)
        // After silence it must recover upward
        assertTrue("Expected release recovery after silence, got ${env.last()} vs ${env[3]}", env.last() > env[3])
        // Offset helper respects pre-roll silence
        assertEquals(1f, computeSmartDuckGain(env, timeMs = 50L, narrationOffsetMs = 1000L), 0.01f)
    }

    @Test
    fun detectSilenceTrim_findsLeadingAndTrailingSilenceWithPad() {
        val env = FloatArray(30) { idx ->
            if (idx in 10..19) 0.8f else 0.0f
        }
        val trim = detectSilenceTrim(env, windowMs = 100, silenceRatio = 0.1f, minUsefulSec = 0.35f)
        assertTrue(trim.hasUsefulTrim)
        assertTrue(trim.leadingSilenceSec >= 0.7f)
        assertTrue(trim.trailingSilenceSec >= 0.7f)
        assertTrue(trim.endTrimSec > trim.startTrimSec)
    }

    @Test
    fun auditSubtitles_and_autoFixSubtitles_repairOverlapsAndLongLines() {
        val messySrt = """
            1
            00:00:00,000 --> 00:00:03,000
            هذا سطر عربي طويل جداً جداً يجب تقسيمه تلقائياً حتى يسهل قراءته على شاشة الهاتف الصغيرة دون أي إجهاد

            2
            00:00:02,000 --> 00:00:02,300
            تداخل وقراءة سريعة

            3
            00:00:04,000 --> 00:00:03,500
            نهاية قبل البداية
        """.trimIndent()

        val auditBefore = auditSubtitles(messySrt)
        assertTrue(auditBefore.overlapCount >= 1)
        assertTrue(auditBefore.longLineCount >= 1)
        assertTrue(auditBefore.issues.size >= 3)

        val (fixed, fixes) = autoFixSubtitles(messySrt)
        assertTrue(fixes >= 2)
        val auditAfter = auditSubtitles(fixed)
        assertEquals(0, auditAfter.overlapCount)
        assertEquals(0, auditAfter.longLineCount)
        assertTrue(auditAfter.healthPercent > auditBefore.healthPercent)
    }

    @Test
    fun editorHistoryStack_supportsUndoRedoAndCapsDepth() {
        val stack = EditorHistoryStack<String>(maxSteps = 3)
        var current = "v0"
        stack.recordBeforeChange(current, nowMs = 1000L, coalesceWindowMs = 0L); current = "v1"
        stack.recordBeforeChange(current, nowMs = 2000L, coalesceWindowMs = 0L); current = "v2"
        stack.recordBeforeChange(current, nowMs = 3000L, coalesceWindowMs = 0L); current = "v3"
        stack.recordBeforeChange(current, nowMs = 4000L, coalesceWindowMs = 0L); current = "v4"

        assertEquals(3, stack.undoCount)
        current = stack.undo(current)!!
        assertEquals("v3", current)
        current = stack.undo(current)!!
        assertEquals("v2", current)
        assertTrue(stack.canRedo)
        current = stack.redo(current)!!
        assertEquals("v3", current)
        // New edit clears redo branch
        stack.recordBeforeChange(current, nowMs = 5000L, coalesceWindowMs = 0L); current = "v3b"
        assertFalse(stack.canRedo)
        assertEquals("v3", stack.undo(current))
    }

    @Test
    fun customTemplates_roundTripAndRepairMalformedJson() {
        val project = VideoProject(
            title = "وثائقي اليمن",
            platform = "Shorts 9:16",
            resolution = "1080",
            fps = 30,
            subtitleFontId = "amiri",
            smartSidechainDuck = true,
            ducking = true
        )
        val tpl = templateFromProject(project, "قالب وثائقي ذهبي")
        val json = serializeTemplates(listOf(tpl))
        val parsed = parseTemplates(json)
        assertEquals(1, parsed.size)
        assertEquals("amiri", parsed.first().subtitleFontId)
        assertEquals("قالب وثائقي ذهبي", parsed.first().name)

        val target = VideoProject(title = "حلقة جديدة", subtitleFontId = "default", smartSidechainDuck = false)
        val applied = applyTemplateToProject(target, parsed.first())
        assertEquals("Shorts 9:16", applied.platform)
        assertEquals("amiri", applied.subtitleFontId)
        assertTrue(applied.smartSidechainDuck)
        assertTrue(applied.ducking)

        assertTrue(parseTemplates("{broken json").isEmpty())
    }

    @Test
    fun buildAssistantProjectInsights_and_taifVoicePlan_workOffline() {
        val p = VideoProject(
            title = "تجربة طيف",
            musicAudioUri = "content://music",
            narrationAudioUri = "content://narr",
            ducking = false,
            smartSidechainDuck = false,
            scenes = listOf(Scene(title = "المقدمة"), Scene(title = "الخاتمة"))
        )
        val insights = buildAssistantProjectInsights(p)
        assertTrue(insights.any { it.targetSection == EditorSection.SCENES })
        assertTrue(insights.any { it.targetSection == EditorSection.AUDIO })

        val plan = taifVoicePlanForProject(p, taifDialects.first(), taifVoiceRoles.first())
        assertEquals(2, plan.size)
        assertTrue(plan.first().line.isNotBlank())
        assertNotNull(plan.last().presetId)
    }

    @Test
    fun videoProject_serializationBackwardCompatibleForUpgradeFields() {
        val legacyJson = """[{"id":"p1","title":"قديم","scenes":[]}]"""
        val loaded = parseProjects(legacyJson)
        assertEquals(1, loaded.size)
        assertEquals("cairo", loaded.first().subtitleFontId)
        assertTrue(loaded.first().smartSidechainDuck)

        val updated = loaded.first().copy(subtitleFontId = "tajawal", smartSidechainDuck = false)
        val roundTripped = parseProjects(serializeProjects(listOf(updated))).first()
        assertEquals("tajawal", roundTripped.subtitleFontId)
        assertFalse(roundTripped.smartSidechainDuck)
    }

    @Test
    fun undoOnEmptyHistoryReturnsNull() {
        val stack = EditorHistoryStack<Int>()
        assertNull(stack.undo(1))
        assertNull(stack.redo(1))
    }
}
