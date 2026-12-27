package com.arabicvideostudio.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.media3.common.C
import androidx.media3.common.OverlaySettings
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.StaticOverlaySettings
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.tanh

// ---------------------------------------------------------------------------
// StudioCreatorEngine — Deepened offline creator services:
//  1) RMS onset beat detection, median BPM estimation & Beat-Sync auto-cuts
//  2) Persistent Timeline Markers & beat pins (+ SFX & chapter integration)
//  3) Offline Voice Polish / Denoise DSP (HPF + tilt + soft gate + limiter)
//  4) Text Watermark & animated Lower-Third Banner BitmapOverlays
//  5) High-res RTL Thumbnail Maker Studio generator (1280×720 / 720×1280)
// Strictly 100% offline. Pure helpers tested in StudioCreatorTest.
// ---------------------------------------------------------------------------

// --- 1) Offline Beat-Sync Auto-Cuts ----------------------------------------

data class BeatAnalysisResult(
    val beatTimesSec: List<Float>,
    val estimatedBpm: Int,
    val envelopePeaks: List<Float>
)

/**
 * Detects rhythmic onset/energy peaks from an RMS loudness [rmsEnvelope] spanning
 * [totalDurationSec]. Enforces [minGapSec] spacing so cuts stay watchable.
 */
fun detectBeatPeaksSec(
    rmsEnvelope: FloatArray,
    totalDurationSec: Float,
    minGapSec: Float = 1.5f,
    thresholdRatio: Float = 1.28f
): List<Float> {
    if (rmsEnvelope.size < 4 || !totalDurationSec.isFinite() || totalDurationSec <= 0.5f) {
        return emptyList()
    }
    val stepSec = totalDurationSec / rmsEnvelope.size.toFloat()
    val safeMinGap = minGapSec.coerceAtLeast(0.4f)
    val safeRatio = thresholdRatio.coerceIn(1.05f, 3.0f)

    // Compute local positive energy deltas (simple spectral-free onset flux)
    val flux = FloatArray(rmsEnvelope.size)
    var sum = 0f
    var nonZero = 0
    for (i in 1 until rmsEnvelope.size) {
        val cur = rmsEnvelope[i].let { if (it.isFinite()) max(0f, it) else 0f }
        val prev = rmsEnvelope[i - 1].let { if (it.isFinite()) max(0f, it) else 0f }
        val d = max(0f, cur - prev)
        flux[i] = d * 0.65f + cur * 0.35f
        if (flux[i] > 0.0005f) {
            sum += flux[i]
            nonZero++
        }
    }
    if (nonZero == 0) return emptyList()
    val mean = sum / nonZero.toFloat()
    val threshold = mean * safeRatio

    val beats = mutableListOf<Float>()
    var lastBeatSec = -safeMinGap
    for (i in 1 until flux.size - 1) {
        val v = flux[i]
        val isLocalPeak = v >= flux[i - 1] && v >= flux[i + 1]
        val tSec = i * stepSec
        if (isLocalPeak && v >= threshold && tSec - lastBeatSec >= safeMinGap && tSec < totalDurationSec - 0.3f) {
            beats += ((tSec * 10f).roundToInt() / 10f)
            lastBeatSec = tSec
        }
    }
    return beats
}

/** Estimates median BPM from [beatTimesSec], clamped cleanly to 45..200 BPM (or 0 if sparse). */
fun estimateBpm(beatTimesSec: List<Float>): Int {
    if (beatTimesSec.size < 2) return 0
    val sorted = beatTimesSec.filter { it.isFinite() && it >= 0f }.sorted()
    if (sorted.size < 2) return 0
    val intervals = mutableListOf<Float>()
    for (i in 1 until sorted.size) {
        val dt = sorted[i] - sorted[i - 1]
        if (dt in 0.25f..3.0f) intervals += dt
    }
    if (intervals.isEmpty()) return 0
    intervals.sort()
    val median = intervals[intervals.size / 2]
    if (median <= 0.01f) return 0
    return (60f / median).roundToInt().coerceIn(45, 200)
}

/**
 * Redistributes [scenes] durations to snap cuts smoothly onto detected [beatTimesSec]
 * while enforcing [minSceneSec]..[maxSceneSec]. Returns original list if beats are empty.
 */
fun applyBeatSyncToScenes(
    scenes: List<Scene>,
    beatTimesSec: List<Float>,
    minSceneSec: Int = 2,
    maxSceneSec: Int = 30
): List<Scene> {
    if (scenes.size < 2 || beatTimesSec.isEmpty()) return scenes
    val safeMin = minSceneSec.coerceIn(1, 15)
    val safeMax = maxSceneSec.coerceIn(safeMin, 120)
    val sorted = beatTimesSec.filter { it.isFinite() && it >= safeMin.toFloat() }.sorted()
    if (sorted.isEmpty()) return scenes

    val totalTarget = scenes.sumOf { it.duration.coerceAtLeast(1) }.toFloat()
    val cutTimes = mutableListOf<Float>()
    var prevCut = 0f
    val neededCuts = scenes.size - 1
    for (k in 1..neededCuts) {
        val remainingScenes = scenes.size - k
        val ideal = (totalTarget * k) / scenes.size.toFloat()
        val candidate = sorted.firstOrNull { t ->
            t >= prevCut + safeMin && abs(t - ideal) <= max(2.5f, totalTarget / scenes.size.toFloat()) &&
                (totalTarget - t) >= remainingScenes * safeMin * 0.5f
        } ?: sorted.firstOrNull { t -> t >= prevCut + safeMin }
        val chosen = (candidate ?: (prevCut + max(safeMin.toFloat(), (totalTarget - prevCut) / (remainingScenes + 1))))
            .coerceIn(prevCut + safeMin, prevCut + safeMax)
        cutTimes += chosen
        prevCut = chosen
    }

    return scenes.mapIndexed { idx, scene ->
        val start = if (idx == 0) 0f else cutTimes[idx - 1]
        val end = if (idx < cutTimes.size) cutTimes[idx] else max(start + safeMin, totalTarget)
        val dur = (end - start).roundToInt().coerceIn(safeMin, safeMax)
        scene.copy(duration = dur)
    }
}

/** Runs real local RMS energy beat analysis on [musicUri] off the main thread. */
fun analyzeMusicBeats(context: Context, musicUri: String, fallbackDurationSec: Float): BeatAnalysisResult {
    if (musicUri.isBlank()) return BeatAnalysisResult(emptyList(), 0, emptyList())
    val env = runCatching { AudioEnvelopeCache.extractRmsEnvelope(context, musicUri) }
        .getOrDefault(FloatArray(0))
    if (env.isEmpty()) return BeatAnalysisResult(emptyList(), 0, emptyList())
    val totalSec = fallbackDurationSec.coerceAtLeast(4f)
    val beats = detectBeatPeaksSec(env, totalSec)
    // Raw BPM estimate using tighter gap for true tempo measurement
    val fineBeats = detectBeatPeaksSec(env, totalSec, minGapSec = 0.35f, thresholdRatio = 1.35f)
    val bpm = estimateBpm(fineBeats).takeIf { it > 0 } ?: estimateBpm(beats)
    val bars = computeWaveformPeaks(env, bars = 52)
    return BeatAnalysisResult(beatTimesSec = beats, estimatedBpm = bpm, envelopePeaks = bars)
}

// --- 2) Timeline Markers & Beat Pins ---------------------------------------

data class TimelineMarker(
    val id: String = UUID.randomUUID().toString(),
    val timeSec: Int,
    val label: String
)

/** Parses persisted timeline markers JSON safely (auto-repairing truncated arrays). */
fun parseTimelineMarkers(json: String?): List<TimelineMarker> {
    if (json.isNullOrBlank()) return emptyList()
    return runCatching {
        val (repaired, _) = safeRepairJsonArray(json)
        val arr = JSONArray(repaired)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val sec = o.optInt("timeSec", -1)
                if (sec < 0) continue
                val id = o.optString("id").ifBlank { "m_${sec}_$i" }
                val label = o.optString("label").trim().ifBlank { "علامة ${formatChapterTimestamp(sec)}" }
                add(TimelineMarker(id = id, timeSec = sec.coerceIn(0, 7200), label = label.take(48)))
            }
        }.sortedBy { it.timeSec }
    }.getOrDefault(emptyList())
}

fun serializeTimelineMarkers(markers: List<TimelineMarker>): String {
    val arr = JSONArray()
    markers.sortedBy { it.timeSec }.take(120).forEach { m ->
        arr.put(
            JSONObject()
                .put("id", m.id)
                .put("timeSec", m.timeSec.coerceIn(0, 7200))
                .put("label", m.label.trim().take(48))
        )
    }
    return arr.toString()
}

fun addTimelineMarker(project: VideoProject, timeSec: Int, label: String): VideoProject {
    val safeSec = timeSec.coerceIn(0, 7200)
    val safeLabel = label.trim().ifBlank { "علامة ${formatChapterTimestamp(safeSec)}" }.take(48)
    val existing = parseTimelineMarkers(project.timelineMarkersJson)
    // Deduplicate markers sitting on the exact same second by updating label
    val next = existing.filterNot { it.timeSec == safeSec } + TimelineMarker(timeSec = safeSec, label = safeLabel)
    return project.copy(timelineMarkersJson = serializeTimelineMarkers(next))
}

fun removeTimelineMarker(project: VideoProject, markerId: String): VideoProject {
    val next = parseTimelineMarkers(project.timelineMarkersJson).filterNot { it.id == markerId }
    return project.copy(timelineMarkersJson = serializeTimelineMarkers(next))
}

fun mergeBeatsAsMarkers(project: VideoProject, beatTimesSec: List<Float>, maxCount: Int = 16): VideoProject {
    val existing = parseTimelineMarkers(project.timelineMarkersJson).toMutableList()
    beatTimesSec.take(maxCount.coerceIn(1, 40)).forEachIndexed { idx, t ->
        val sec = t.roundToInt().coerceIn(0, 7200)
        if (existing.none { abs(it.timeSec - sec) < 1 }) {
            existing += TimelineMarker(timeSec = sec, label = "إيقاع ${idx + 1}")
        }
    }
    return project.copy(timelineMarkersJson = serializeTimelineMarkers(existing))
}

/** Returns sorted unique SFX timestamps (seconds) from project timeline markers. */
fun generateSfxOffsetsFromMarkers(markers: List<TimelineMarker>): List<Float> =
    markers.map { it.timeSec.toFloat().coerceAtLeast(0f) }.distinct().sorted().take(12)

/** Merges scene start chapters with explicit [markers], enforcing 00:00 start & sorting. */
fun mergeMarkersIntoChapters(sceneLines: List<Pair<Int, String>>, markers: List<TimelineMarker>): String {
    val entries = LinkedHashMap<Int, String>()
    sceneLines.forEach { (sec, title) ->
        val clean = title.replace(Regex("[\\r\\n]+"), " ").trim().take(60)
        if (clean.isNotBlank()) entries[max(0, sec)] = clean
    }
    markers.forEach { m ->
        val clean = m.label.replace(Regex("[\\r\\n]+"), " ").trim().take(60)
        if (clean.isNotBlank()) entries[max(0, m.timeSec)] = clean
    }
    if (entries.isEmpty()) return ""
    if (!entries.containsKey(0)) entries[0] = "المقدمة"
    return entries.keys.sorted().joinToString("\n") { sec ->
        "${formatChapterTimestamp(sec)} ${entries[sec].orEmpty()}"
    }
}

// --- 3) Offline Voice Polish / Denoise DSP ---------------------------------

data class VoiceEqPreset(
    val id: String,
    val labelAr: String,
    val labelEn: String,
    val descAr: String,
    val hpCutoffHz: Float,
    val presenceBoost: Float,   // high-shelf emphasis around 2-5 kHz
    val warmthBoost: Float,     // subtle low-mid lift
    val gateThreshold: Float,   // linear 0..0.15 soft noise gate
    val compRatio: Float,       // soft compression factor
    val makeupGain: Float
)

val voiceEqPresets: List<VoiceEqPreset> = listOf(
    VoiceEqPreset(
        id = "none",
        labelAr = "أصلي",
        labelEn = "Original",
        descAr = "بدون تعديل على خامة الصوت",
        hpCutoffHz = 0f,
        presenceBoost = 0f,
        warmthBoost = 0f,
        gateThreshold = 0f,
        compRatio = 1f,
        makeupGain = 1f
    ),
    VoiceEqPreset(
        id = "podcast_warm",
        labelAr = "بودكاست دافئ",
        labelEn = "Podcast Warm",
        descAr = "دفء إذاعي مع عزل ضوضاء الغرفة الخفيف",
        hpCutoffHz = 85f,
        presenceBoost = 0.22f,
        warmthBoost = 0.16f,
        gateThreshold = 0.014f,
        compRatio = 2.4f,
        makeupGain = 1.18f
    ),
    VoiceEqPreset(
        id = "radio_clear",
        labelAr = "راديو واضح",
        labelEn = "Radio Clear",
        descAr = "وضوح عالٍ لمخارج الحروف العربية وحضور قوي",
        hpCutoffHz = 115f,
        presenceBoost = 0.36f,
        warmthBoost = 0.05f,
        gateThreshold = 0.018f,
        compRatio = 2.9f,
        makeupGain = 1.24f
    ),
    VoiceEqPreset(
        id = "room_clean",
        labelAr = "عزل الغرفة",
        labelEn = "Room Clean",
        descAr = "خفض طنين المكيف والضجيج مع ضغط متوازن",
        hpCutoffHz = 130f,
        presenceBoost = 0.14f,
        warmthBoost = 0f,
        gateThreshold = 0.028f,
        compRatio = 2.1f,
        makeupGain = 1.12f
    )
)

fun voiceEqPresetById(id: String): VoiceEqPreset =
    voiceEqPresets.firstOrNull { it.id == id } ?: voiceEqPresets.first()

/** Stateful single-channel DSP filter chain shared by A/B WAV preview and Media3 export. */
private class VoiceEqChannelState(sampleRate: Int, private val preset: VoiceEqPreset) {
    private val sr = sampleRate.coerceIn(8000, 96000).toFloat()
    private val hpAlpha: Float = if (preset.hpCutoffHz > 0f) {
        val rc = 1f / (2f * PI.toFloat() * preset.hpCutoffHz)
        val dt = 1f / sr
        (rc / (rc + dt)).coerceIn(0.5f, 0.999f)
    } else 0f
    private val warmAlpha: Float = (1f - exp((-2.0 * PI * 320.0) / sr).toFloat()).coerceIn(0.01f, 0.6f)
    private val presAlpha: Float = (1f - exp((-2.0 * PI * 2200.0) / sr).toFloat()).coerceIn(0.05f, 0.9f)

    private var prevIn = 0f
    private var prevHp = 0f
    private var lpWarm = 0f
    private var lpPres = 0f
    private var env = 0f
    private var gateGain = 1f

    fun reset() {
        prevIn = 0f; prevHp = 0f; lpWarm = 0f; lpPres = 0f; env = 0f; gateGain = 1f
    }

    fun process(raw: Float): Float {
        val x = if (raw.isFinite()) raw.coerceIn(-1f, 1f) else 0f
        if (preset.id == "none") return x

        // 1) High-pass rumble filter
        val hp = if (hpAlpha > 0f) {
            val y = hpAlpha * (prevHp + x - prevIn)
            prevIn = x
            prevHp = y
            y
        } else x

        // 2) Warmth low-mid shelf & clarity presence tilt
        lpWarm += warmAlpha * (hp - lpWarm)
        lpPres += presAlpha * (hp - lpPres)
        val highBand = hp - lpPres
        val eq = hp + (lpWarm * preset.warmthBoost) + (highBand * preset.presenceBoost)

        // 3) Envelope follower + soft noise gate
        val absEq = abs(eq)
        val envCoeff = if (absEq > env) 0.12f else 0.0025f
        env += envCoeff * (absEq - env)
        val targetGate = if (preset.gateThreshold > 0f && env < preset.gateThreshold) {
            (env / preset.gateThreshold).let { it * it }.coerceIn(0.18f, 1f)
        } else 1f
        gateGain += 0.05f * (targetGate - gateGain)
        var y = eq * gateGain

        // 4) Soft-knee compressor + makeup gain + tanh safety limiter
        val knee = 0.42f
        if (env > knee && preset.compRatio > 1f) {
            val excess = env - knee
            val targetEnv = knee + (excess / preset.compRatio)
            val compGain = (targetEnv / max(0.0001f, env)).coerceIn(0.25f, 1f)
            y *= compGain
        }
        val limited = tanh((y * preset.makeupGain).toDouble()).toFloat()
        return if (limited.isFinite()) limited.coerceIn(-0.98f, 0.98f) else 0f
    }
}

/**
 * Applies [presetId] offline DSP (HPF + warmth/presence EQ + soft noise gate + limiter)
 * to 16-bit mono PCM samples. Safe on empty/short arrays and NaN-proof.
 */
fun applyVoiceEqDsp(samples: ShortArray, sampleRate: Int, presetId: String): ShortArray {
    if (samples.isEmpty()) return samples
    val preset = voiceEqPresetById(presetId)
    if (preset.id == "none") return samples.copyOf()
    val state = VoiceEqChannelState(sampleRate, preset)
    val out = ShortArray(samples.size)
    for (i in samples.indices) {
        val processed = state.process(samples[i] / 32768f)
        out[i] = (processed * 32767f).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }
    return out
}

/** Media3 AudioProcessor baking [presetId] into BOTH MP4 video export & Podcast M4A export. */
@androidx.annotation.OptIn(UnstableApi::class)
class VoiceEqAudioProcessor(private val presetId: String) : BaseAudioProcessor() {
    private val preset = voiceEqPresetById(presetId)
    private var chains: Array<VoiceEqChannelState> = emptyArray()

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        chains = if (preset.id == "none") emptyArray()
        else Array(max(1, inputAudioFormat.channelCount)) {
            VoiceEqChannelState(inputAudioFormat.sampleRate, preset)
        }
        return inputAudioFormat
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        chains.forEach { it.reset() }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val format = inputAudioFormat
        val output = replaceOutputBuffer(inputBuffer.remaining())
        if (preset.id == "none" || format.encoding != C.ENCODING_PCM_16BIT ||
            format.channelCount <= 0 || chains.isEmpty()
        ) {
            output.put(inputBuffer)
            output.flip()
            return
        }
        inputBuffer.order(ByteOrder.nativeOrder())
        output.order(ByteOrder.nativeOrder())
        val frameSize = 2 * format.channelCount
        var offset = inputBuffer.position()
        val end = inputBuffer.limit()
        while (offset + frameSize <= end) {
            for (ch in 0 until format.channelCount) {
                val sample = inputBuffer.getShort(offset + ch * 2)
                val processed = chains[min(ch, chains.size - 1)].process(sample / 32768f)
                output.putShort(
                    (processed * 32767f).roundToInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        .toShort()
                )
            }
            offset += frameSize
        }
        inputBuffer.position(offset)
        output.flip()
    }
}

// --- 4) Text Watermark & Lower-Third Banner Overlays -----------------------

/** True when the animated lower-third card should be shown at [positionMs]. */
fun isLowerThirdVisibleAtMs(
    project: VideoProject,
    positionMs: Long,
    startDelayMs: Long = 600L,
    durationMs: Long = 4_800L
): Boolean {
    if (!project.lowerThirdEnabled || project.lowerThirdTitle.isBlank()) return false
    return positionMs in startDelayMs..(startDelayMs + durationMs)
}

/** Renders a crisp broadcast-style RTL lower-third banner Bitmap for video export. */
fun renderLowerThirdOverlayBitmap(
    title: String,
    subtitle: String,
    widthPx: Int,
    typeface: Typeface? = null
): Bitmap {
    val safeW = widthPx.coerceIn(280, 1200)
    val safeH = (safeW * 0.24f).roundToInt().coerceIn(78, 220)
    val bmp = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)

    val pad = safeH * 0.08f
    val cardRect = RectF(pad, pad, safeW - pad, safeH - pad)
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f, 0f, safeW.toFloat(), safeH.toFloat(),
            intArrayOf(0xE80F172A.toInt(), 0xDF1E293B.toInt()),
            null, Shader.TileMode.CLAMP
        )
    }
    canvas.drawRoundRect(cardRect, safeH * 0.18f, safeH * 0.18f, bgPaint)

    // Gold/cyan accent bar on RTL end side
    val barW = max(6f, safeW * 0.018f)
    val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF38BDF8.toInt() }
    canvas.drawRoundRect(
        RectF(cardRect.right - barW - 4f, cardRect.top + 8f, cardRect.right - 4f, cardRect.bottom - 8f),
        barW / 2f, barW / 2f, accentPaint
    )

    val textWidth = (cardRect.width() - barW - 36f).roundToInt().coerceAtLeast(100)
    val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        textSize = (safeH * 0.31f).coerceIn(18f, 44f)
        isFakeBoldText = true
        if (typeface != null) this.typeface = typeface
    }
    val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFBAE6FD.toInt()
        textSize = (safeH * 0.20f).coerceIn(13f, 28f)
        if (typeface != null) this.typeface = typeface
    }
    val safeTitle = title.trim().take(64)
    val safeSub = subtitle.trim().take(80)

    val tLayout = StaticLayout.Builder.obtain(safeTitle, 0, safeTitle.length, titlePaint, textWidth)
        .setAlignment(Layout.Alignment.ALIGN_OPPOSITE)
        .setMaxLines(1)
        .build()

    canvas.save()
    val startX = cardRect.left + 16f
    val topY = if (safeSub.isNotBlank()) cardRect.top + safeH * 0.17f else cardRect.centerY() - tLayout.height / 2f
    canvas.translate(startX, topY)
    tLayout.draw(canvas)
    if (safeSub.isNotBlank()) {
        val sLayout = StaticLayout.Builder.obtain(safeSub, 0, safeSub.length, subPaint, textWidth)
            .setAlignment(Layout.Alignment.ALIGN_OPPOSITE)
            .setMaxLines(1)
            .build()
        canvas.translate(0f, tLayout.height + 4f)
        sLayout.draw(canvas)
    }
    canvas.restore()
    return bmp
}

/** Renders a clean pill-styled text watermark (`@handle` or channel name). */
fun renderTextWatermarkBitmap(
    text: String,
    fontSizePx: Float = 30f,
    typeface: Typeface? = null
): Bitmap {
    val clean = text.trim().take(40)
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        textSize = fontSizePx.coerceIn(16f, 56f)
        isFakeBoldText = true
        setShadowLayer(4f, 0f, 1.5f, 0xCC000000.toInt())
        if (typeface != null) this.typeface = typeface
    }
    val tw = paint.measureText(clean).roundToInt().coerceIn(48, 860)
    val padX = 22
    val padY = 12
    val w = tw + padX * 2
    val h = (paint.textSize * 1.4f).roundToInt() + padY * 2
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x7A0F172A }
    canvas.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), h / 2f, h / 2f, bgPaint)
    val fm = paint.fontMetrics
    val textY = h / 2f - (fm.ascent + fm.descent) / 2f
    canvas.drawText(clean, (w - tw) / 2f, textY, paint)
    return bmp
}

@androidx.annotation.OptIn(UnstableApi::class)
class LowerThirdOverlay(
    private val bitmap: Bitmap,
    private val startDelayMs: Long = 600L,
    private val durationMs: Long = 4_800L
) : BitmapOverlay() {
    private val invisible: OverlaySettings = StaticOverlaySettings.Builder().setAlphaScale(0f).build()
    override fun getBitmap(presentationTimeUs: Long): Bitmap = bitmap
    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
        val tMs = presentationTimeUs / 1000L
        val endMs = startDelayMs + durationMs
        if (tMs < startDelayMs || tMs > endMs) return invisible
        val alpha = when {
            tMs < startDelayMs + 450L -> ((tMs - startDelayMs) / 450f).coerceIn(0f, 1f)
            tMs > endMs - 450L -> ((endMs - tMs) / 450f).coerceIn(0f, 1f)
            else -> 1f
        }
        return StaticOverlaySettings.Builder()
            .setBackgroundFrameAnchor(0f, -0.58f)
            .setOverlayFrameAnchor(0f, 0f)
            .setAlphaScale(alpha)
            .build()
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
class TextWatermarkOverlay(
    private val bitmap: Bitmap,
    private val position: String,
    private val opacity: Float
) : BitmapOverlay() {
    override fun getBitmap(presentationTimeUs: Long): Bitmap = bitmap
    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
        val (ax, ay) = when (position) {
            "top_start" -> -0.82f to 0.84f
            "top_end" -> 0.82f to 0.84f
            "bottom_start" -> -0.82f to -0.84f
            "center" -> 0f to 0f
            else -> 0.82f to -0.84f
        }
        return StaticOverlaySettings.Builder()
            .setBackgroundFrameAnchor(ax, ay)
            .setOverlayFrameAnchor(ax, ay)
            .setAlphaScale(opacity.coerceIn(0.15f, 1f))
            .build()
    }
}

// --- 5) Thumbnail Maker Studio (1280×720 / 720×1280) -----------------------

/** Pure JVM sizing helper: 1280×720 (YouTube 16:9) or 720×1280 (Shorts/Reels 9:16). */
fun thumbnailDimensions(isVertical: Boolean): Pair<Int, Int> =
    if (isVertical) 720 to 1280 else 1280 to 720

private fun androidColorMatrixFor(preset: ColorGradePreset): ColorMatrix {
    val s = preset.saturation.coerceIn(0f, 2f)
    val c = preset.contrast.coerceIn(0.4f, 2f)
    val b = (preset.brightness * 255f).coerceIn(-128f, 128f)
    val invS = 1f - s
    val lr = 0.2126f * invS
    val lg = 0.7152f * invS
    val lb = 0.0722f * invS
    val t = 128f * (1f - c) + b
    return ColorMatrix(
        floatArrayOf(
            (lr + s) * c * preset.rMult, lg * c * preset.rMult, lb * c * preset.rMult, 0f, t,
            lr * c * preset.gMult, (lg + s) * c * preset.gMult, lb * c * preset.gMult, 0f, t,
            lr * c * preset.bMult, lg * c * preset.bMult, (lb + s) * c * preset.bMult, 0f, t,
            0f, 0f, 0f, 1f, 0f
        )
    )
}

/**
 * Generates a real high-resolution YouTube/Shorts thumbnail PNG Bitmap with scene artwork,
 * live [ColorGradePreset] filter, bottom contrast scrim, RTL headline with stroke+shadow,
 * and optional episode badge pill.
 */
fun renderThumbnailBitmap(
    sourceBitmap: Bitmap?,
    title: String,
    badgeText: String,
    preset: ColorGradePreset,
    isVertical: Boolean,
    typeface: Typeface? = null
): Bitmap {
    val (w, h) = thumbnailDimensions(isVertical)
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)

    // Background image (center-crop) or rich cinematic gradient fallback
    if (sourceBitmap != null && sourceBitmap.width > 0 && sourceBitmap.height > 0) {
        val scale = max(w.toFloat() / sourceBitmap.width, h.toFloat() / sourceBitmap.height)
        val drawW = sourceBitmap.width * scale
        val drawH = sourceBitmap.height * scale
        val left = (w - drawW) / 2f
        val top = (h - drawH) / 2f
        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (preset.id != "none") {
            imgPaint.colorFilter = ColorMatrixColorFilter(androidColorMatrixFor(preset))
        }
        canvas.drawBitmap(sourceBitmap, null, RectF(left, top, left + drawW, top + drawH), imgPaint)
    } else {
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(0xFF0B1120.toInt(), 0xFF1E3A8A.toInt(), 0xFF0F172A.toInt()),
                null, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bg)
    }

    // Bottom scrim gradient for crisp Arabic headline contrast
    val scrim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f, h * 0.35f, 0f, h.toFloat(),
            intArrayOf(0x00000000, 0x99020617.toInt(), 0xE8020617.toInt()),
            null, Shader.TileMode.CLAMP
        )
    }
    canvas.drawRect(0f, h * 0.35f, w.toFloat(), h.toFloat(), scrim)

    // Subtle outer accent frame
    val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = if (isVertical) 10f else 8f
        color = 0x5538BDF8
    }
    canvas.drawRect(framePaint.strokeWidth / 2f, framePaint.strokeWidth / 2f,
        w - framePaint.strokeWidth / 2f, h - framePaint.strokeWidth / 2f, framePaint)

    val padX = w * 0.06f
    val padY = h * 0.06f

    // Optional badge pill (top-end)
    val cleanBadge = badgeText.trim().take(24)
    if (cleanBadge.isNotBlank()) {
        val bp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF0F172A.toInt()
            textSize = min(w, h) * 0.052f
            isFakeBoldText = true
            if (typeface != null) this.typeface = typeface
        }
        val bw = bp.measureText(cleanBadge) + 52f
        val bh = bp.textSize * 1.65f
        val br = RectF(w - padX - bw, padY, w - padX, padY + bh)
        val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFACC15.toInt() }
        canvas.drawRoundRect(br, bh / 2f, bh / 2f, pillBg)
        val fm = bp.fontMetrics
        canvas.drawText(cleanBadge, br.left + 26f, br.centerY() - (fm.ascent + fm.descent) / 2f, bp)
    }

    // Bold RTL headline with dark outline stroke + fill
    val safeTitle = title.trim().ifBlank { "استوديو الفيديو العربي" }.take(90)
    val textWidth = (w - padX * 2f).roundToInt().coerceAtLeast(160)
    val baseSize = min(w, h) * (if (isVertical) 0.115f else 0.108f)

    val strokePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.BLACK
        style = Paint.Style.STROKE
        strokeWidth = baseSize * 0.16f
        strokeJoin = Paint.Join.ROUND
        textSize = baseSize
        isFakeBoldText = true
        if (typeface != null) this.typeface = typeface
    }
    val fillPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.FILL
        textSize = baseSize
        isFakeBoldText = true
        setShadowLayer(10f, 0f, 5f, 0xCC000000.toInt())
        if (typeface != null) this.typeface = typeface
    }
    val strokeLayout = StaticLayout.Builder.obtain(safeTitle, 0, safeTitle.length, strokePaint, textWidth)
        .setAlignment(Layout.Alignment.ALIGN_OPPOSITE)
        .setMaxLines(3)
        .build()
    val fillLayout = StaticLayout.Builder.obtain(safeTitle, 0, safeTitle.length, fillPaint, textWidth)
        .setAlignment(Layout.Alignment.ALIGN_OPPOSITE)
        .setMaxLines(3)
        .build()

    val drawTop = (h - padY - fillLayout.height).coerceAtLeast(h * 0.25f)
    canvas.save()
    canvas.translate(padX, drawTop)
    strokeLayout.draw(canvas)
    fillLayout.draw(canvas)
    canvas.restore()

    return out
}

/** Saves [bitmap] as PNG inside `cacheDir/thumbnails/` with strict path traversal checks. */
fun saveThumbnailFile(context: Context, bitmap: Bitmap, baseName: String): File? = runCatching {
    val dir = File(context.cacheDir, "thumbnails").apply { mkdirs() }
    val safeName = sanitizeFileName(baseName, "thumbnail")
    val outFile = File(dir, "${safeName}_thumb.png")
    if (!isFileInsideDir(outFile, context.cacheDir)) return@runCatching null
    FileOutputStream(outFile).use { stream ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 96, stream)
    }
    outFile.takeIf { it.exists() && it.length() > 100L }
}.getOrNull()
