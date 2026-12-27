package com.arabicvideostudio.app

import android.content.Context
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.res.ResourcesCompat
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

// ---------------------------------------------------------------------------
// StudioUpgradeEngine — Pure, offline-first, crash-safe engines for:
//  1) Bundled Arabic fonts (Cairo, Tajawal, Amiri, Default) for UI & MP4 burn-in
//  2) Real RMS speech-envelope extraction for Sidechain Ducking & Auto-Trim
//  3) Real audio waveform peak extraction (with safe LRU-like cache)
//  4) Subtitle quality audit (overlaps, long lines, fast CPS) & one-tap Auto-Fix
// Zero network calls, zero new permissions, all IO capped & exception-guarded.
// ---------------------------------------------------------------------------

// --- 1) Bundled Arabic Font Registry ---------------------------------------

data class StudioFontOption(
    val id: String,
    val labelAr: String,
    val labelEn: String,
    val sample: String,
    val resId: Int?
)

val studioFontOptions: List<StudioFontOption> = listOf(
    StudioFontOption("default", "افتراضي النظام", "System Default", "مرحباً بالعالم", null),
    StudioFontOption("cairo", "القاهرة (Cairo)", "Cairo", "خط عربي عصري وواضح", R.font.cairo),
    StudioFontOption("tajawal", "تجوال (Tajawal)", "Tajawal", "مناسب للترجمة السريعة", R.font.tajawal),
    StudioFontOption("amiri", "أميري (Amiri)", "Amiri", "طابع سينمائي ووثائقي", R.font.amiri)
)

object StudioFontRegistry {
    private val typefaceCache = ConcurrentHashMap<String, Typeface>()

    fun optionById(id: String): StudioFontOption =
        studioFontOptions.firstOrNull { it.id == id } ?: studioFontOptions.first()

    fun fontFamilyFor(id: String): FontFamily = when (id) {
        "cairo" -> FontFamily(Font(R.font.cairo, FontWeight.Normal))
        "tajawal" -> FontFamily(Font(R.font.tajawal, FontWeight.Normal))
        "amiri" -> FontFamily(Font(R.font.amiri, FontWeight.Normal))
        else -> FontFamily.SansSerif
    }

    /** Loads and caches a [Typeface] safely for MP4 subtitle burn-in spans. */
    fun typefaceFor(context: Context, id: String): Typeface? {
        val option = optionById(id)
        val resId = option.resId ?: return null
        typefaceCache[option.id]?.let { return it }
        val loaded = runCatching {
            ResourcesCompat.getFont(context.applicationContext, resId)
        }.getOrNull() ?: return null
        typefaceCache[option.id] = loaded
        return loaded
    }
}

// --- 2) Pure RMS Envelope, Sidechain Ducking & Silence Auto-Trim -----------

data class SilenceTrimSuggestion(
    val startTrimSec: Float,
    val endTrimSec: Float,
    val totalDurationSec: Float,
    val leadingSilenceSec: Float,
    val trailingSilenceSec: Float,
    val hasUsefulTrim: Boolean
)

/**
 * Downsamples an arbitrary RMS amplitude envelope into [bars] normalized peaks (0..1).
 * Pure and safe on empty, tiny, or NaN-containing inputs.
 */
fun computeWaveformPeaks(envelope: FloatArray, bars: Int = 72): List<Float> {
    if (envelope.isEmpty() || bars <= 0) return emptyList()
    val safe = FloatArray(envelope.size) { i ->
        val v = envelope[i]
        if (v.isFinite() && v > 0f) v else 0f
    }
    val peak = safe.maxOrNull()?.takeIf { it > 0.0001f } ?: return List(bars) { 0.08f }
    val out = ArrayList<Float>(bars)
    for (b in 0 until bars) {
        val start = (b.toLong() * safe.size / bars).toInt().coerceIn(0, safe.size - 1)
        val end = (((b + 1).toLong() * safe.size) / bars).toInt().coerceIn(start + 1, safe.size)
        var maxVal = 0f
        for (i in start until end) {
            if (safe[i] > maxVal) maxVal = safe[i]
        }
        out.add((maxVal / peak).coerceIn(0.05f, 1f))
    }
    return out
}

/**
 * Computes a smooth music ducking gain envelope (0..1) from narration RMS bins.
 * Each bin represents [windowMs] milliseconds. Smooth attack & release avoid pumping.
 */
fun computeDuckingEnvelope(
    narrationRms: FloatArray,
    duckedGain: Float,
    speechThreshold: Float = 0.08f,
    attackMs: Int = 120,
    releaseMs: Int = 360,
    windowMs: Int = 100
): FloatArray {
    if (narrationRms.isEmpty()) return FloatArray(0)
    val floor = duckedGain.coerceIn(0.05f, 1f)
    val maxRms = narrationRms.maxOrNull()?.takeIf { it.isFinite() && it > 0.001f }
        ?: return FloatArray(narrationRms.size) { 1f }
    val threshold = speechThreshold.coerceIn(0.01f, 0.9f) * maxRms
    val attackStep = (windowMs.toFloat() / max(20, attackMs)).coerceIn(0.05f, 1f)
    val releaseStep = (windowMs.toFloat() / max(40, releaseMs)).coerceIn(0.02f, 1f)

    val out = FloatArray(narrationRms.size)
    var current = 1f
    for (i in narrationRms.indices) {
        val rms = narrationRms[i].let { if (it.isFinite()) it else 0f }
        val target = if (rms >= threshold) floor else 1f
        current = if (target < current) {
            max(target, current - (current - target) * attackStep)
        } else {
            min(target, current + (target - current) * releaseStep)
        }
        out[i] = current.coerceIn(floor, 1f)
    }
    return out
}

/** Reads the ducking gain at [timeMs] (clamping safely outside envelope range). */
fun computeSmartDuckGain(
    gainEnvelope: FloatArray,
    timeMs: Long,
    narrationOffsetMs: Long = 0L,
    windowMs: Int = 100
): Float {
    if (gainEnvelope.isEmpty() || windowMs <= 0) return 1f
    val localMs = timeMs - narrationOffsetMs
    if (localMs < 0L) return 1f
    val idx = (localMs / windowMs).toInt()
    if (idx >= gainEnvelope.size) return 1f
    val g = gainEnvelope[idx]
    return if (g.isFinite()) g.coerceIn(0.05f, 1f) else 1f
}

/** Detects leading & trailing silence regions from an RMS envelope. */
fun detectSilenceTrim(
    rmsEnvelope: FloatArray,
    windowMs: Int = 100,
    silenceRatio: Float = 0.06f,
    minUsefulSec: Float = 0.35f
): SilenceTrimSuggestion {
    if (rmsEnvelope.isEmpty() || windowMs <= 0) {
        return SilenceTrimSuggestion(0f, 0f, 0f, 0f, 0f, false)
    }
    val totalSec = (rmsEnvelope.size * windowMs) / 1000f
    val maxRms = rmsEnvelope.maxOrNull()?.takeIf { it.isFinite() && it > 0.001f }
        ?: return SilenceTrimSuggestion(0f, 0f, totalSec, totalSec, 0f, false)
    val thresh = maxRms * silenceRatio.coerceIn(0.01f, 0.5f)
    val firstActive = rmsEnvelope.indexOfFirst { it.isFinite() && it >= thresh }
    val lastActive = rmsEnvelope.indexOfLast { it.isFinite() && it >= thresh }
    if (firstActive < 0 || lastActive < firstActive) {
        return SilenceTrimSuggestion(0f, 0f, totalSec, totalSec, 0f, false)
    }
    // Keep a tiny 150ms breathing pad on both ends so words never clip
    val padBins = max(1, 150 / windowMs)
    val trimStartBin = max(0, firstActive - padBins)
    val trimEndBin = min(rmsEnvelope.size - 1, lastActive + padBins)
    val leadSec = (trimStartBin * windowMs) / 1000f
    val trailSec = ((rmsEnvelope.size - 1 - trimEndBin) * windowMs) / 1000f
    val endTrimPos = ((trimEndBin + 1) * windowMs) / 1000f
    val useful = leadSec >= minUsefulSec || trailSec >= minUsefulSec
    return SilenceTrimSuggestion(
        startTrimSec = leadSec,
        endTrimSec = if (trailSec >= minUsefulSec) endTrimPos else 0f,
        totalDurationSec = totalSec,
        leadingSilenceSec = leadSec,
        trailingSilenceSec = trailSec,
        hasUsefulTrim = useful && (totalSec - leadSec - trailSec) >= 0.5f
    )
}

/**
 * Decodes an audio URI into RMS bins (1 bin per [windowMs]) off the main thread.
 * Hard-capped at [maxDurationSec] seconds so huge files can never cause OOM/ANR.
 */
object AudioEnvelopeCache {
    private val cache = ConcurrentHashMap<String, FloatArray>()
    private const val MAX_CACHE_ENTRIES = 24

    fun clear() = cache.clear()

    fun extractRmsEnvelope(
        context: Context,
        uriString: String,
        windowMs: Int = 100,
        maxDurationSec: Int = 180
    ): FloatArray {
        if (uriString.isBlank()) return FloatArray(0)
        val key = "$uriString|$windowMs|$maxDurationSec"
        cache[key]?.let { return it }

        val extracted = runCatching {
            decodeRmsEnvelopeInternal(context, uriString, windowMs, maxDurationSec)
        }.getOrDefault(FloatArray(0))

        if (extracted.isNotEmpty()) {
            if (cache.size >= MAX_CACHE_ENTRIES) {
                cache.keys.firstOrNull()?.let { cache.remove(it) }
            }
            cache[key] = extracted
        }
        return extracted
    }

    private fun decodeRmsEnvelopeInternal(
        context: Context,
        uriString: String,
        windowMs: Int,
        maxDurationSec: Int
    ): FloatArray {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context.applicationContext, Uri.parse(uriString), null)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    format = f
                    break
                }
            }
            if (trackIndex < 0 || format == null) return FloatArray(0)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return FloatArray(0)
            val sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE))
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000) else 44100
            val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT))
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8) else 1

            extractor.selectTrack(trackIndex)
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val framesPerWindow = max(1, (sampleRate.toLong() * windowMs / 1000L).toInt())
            val maxBins = max(1, maxDurationSec * 1000 / windowMs)
            val bins = ArrayList<Float>(min(maxBins, 600))

            var sumSq = 0.0
            var framesInBin = 0
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val maxFramesBudget = maxDurationSec.toLong() * sampleRate
            var totalFrames = 0L
            val startedMs = System.currentTimeMillis()

            while (!outputDone && bins.size < maxBins && totalFrames < maxFramesBudget) {
                // Hard 6-second wall-clock guard so corrupt codecs never hang export/UI
                if (System.currentTimeMillis() - startedMs > 6_000L) break

                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val read = extractor.readSampleData(inBuf, 0)
                            if (read < 0) {
                                codec.queueInputBuffer(
                                    inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, read, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, 10_000L)
                if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        val frameCount = shortBuf.remaining() / channels
                        for (f in 0 until frameCount) {
                            var mono = 0f
                            for (c in 0 until channels) {
                                mono += shortBuf.get() / 32768f
                            }
                            mono /= channels
                            sumSq += (mono * mono).toDouble()
                            framesInBin++
                            totalFrames++
                            if (framesInBin >= framesPerWindow) {
                                bins.add(sqrt(sumSq / framesInBin).toFloat())
                                sumSq = 0.0
                                framesInBin = 0
                                if (bins.size >= maxBins) break
                            }
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                } else if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER && inputDone) {
                    break
                }
            }
            if (framesInBin > 0 && bins.size < maxBins) {
                bins.add(sqrt(sumSq / framesInBin).toFloat())
            }
            return bins.toFloatArray()
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }
}

/**
 * Media3 AudioProcessor applying true envelope-following Sidechain Ducking
 * to the music track during local MP4 export. Falls back to identity on errors.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class SmartDuckAudioProcessor(
    private val gainEnvelope: FloatArray,
    private val narrationOffsetMs: Long = 0L,
    private val windowMs: Int = 100
) : BaseAudioProcessor() {
    private var framesProcessed: Long = 0L

    override fun onConfigure(
        inputAudioFormat: AudioProcessor.AudioFormat
    ): AudioProcessor.AudioFormat {
        framesProcessed = 0L
        if (gainEnvelope.isEmpty() ||
            inputAudioFormat.encoding != androidx.media3.common.C.ENCODING_PCM_16BIT
        ) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun onFlush() {
        framesProcessed = 0L
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val frameSize = inputAudioFormat.bytesPerFrame
        if (frameSize <= 0 || inputAudioFormat.sampleRate <= 0) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }
        val frameCount = remaining / frameSize
        val out = replaceOutputBuffer(frameCount * frameSize)
        val channels = inputAudioFormat.channelCount
        val sampleRate = inputAudioFormat.sampleRate
        var offset = inputBuffer.position()
        for (i in 0 until frameCount) {
            val timeMs = framesProcessed * 1000L / sampleRate
            val gain = computeSmartDuckGain(gainEnvelope, timeMs, narrationOffsetMs, windowMs)
            for (c in 0 until channels) {
                val sample = inputBuffer.getShort(offset + c * 2)
                val scaled = (sample * gain)
                    .toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
                out.putShort(scaled)
            }
            offset += frameSize
            framesProcessed++
        }
        inputBuffer.position(offset)
        out.flip()
    }
}

// --- 3) Subtitle Quality Audit & One-Tap Auto-Fix Engine -------------------

enum class SubtitleIssueKind { OVERLAP, LONG_LINE, FAST_CPS, EMPTY_TEXT, BAD_RANGE }

data class SubtitleAuditIssue(
    val cueIndex: Int,
    val kind: SubtitleIssueKind,
    val messageAr: String,
    val messageEn: String
)

data class SubtitleAuditSummary(
    val cueCount: Int,
    val issues: List<SubtitleAuditIssue>,
    val overlapCount: Int,
    val longLineCount: Int,
    val fastCpsCount: Int,
    val healthPercent: Int
)

/** Audits parsed SRT subtitles for overlaps, readability line length, and CPS speed. */
fun auditSubtitles(
    srt: String,
    maxCharsPerLine: Int = 42,
    maxCps: Double = 18.0
): SubtitleAuditSummary {
    val (cues, _) = parseSrt(srt)
    if (cues.isEmpty()) {
        return SubtitleAuditSummary(0, emptyList(), 0, 0, 0, 100)
    }
    val issues = mutableListOf<SubtitleAuditIssue>()
    var overlaps = 0
    var longLines = 0
    var fastCps = 0

    for (i in cues.indices) {
        val c = cues[i]
        val durMs = c.endMs - c.startMs
        if (durMs <= 0L) {
            issues += SubtitleAuditIssue(
                i, SubtitleIssueKind.BAD_RANGE,
                "الكتلة ${i + 1}: توقيت النهاية قبل البداية",
                "Cue ${i + 1}: End time before start time"
            )
        }
        val cleanText = c.text.trim()
        if (cleanText.isEmpty()) {
            issues += SubtitleAuditIssue(
                i, SubtitleIssueKind.EMPTY_TEXT,
                "الكتلة ${i + 1}: نص فارغ",
                "Cue ${i + 1}: Empty text"
            )
            continue
        }
        if (i > 0 && c.startMs < cues[i - 1].endMs) {
            overlaps++
            issues += SubtitleAuditIssue(
                i, SubtitleIssueKind.OVERLAP,
                "تداخل زمني بين الكتلة $i والكتلة ${i + 1}",
                "Timing overlap between cue $i and cue ${i + 1}"
            )
        }
        val longestLine = cleanText.lines().maxOfOrNull { it.length } ?: 0
        if (longestLine > maxCharsPerLine) {
            longLines++
            issues += SubtitleAuditIssue(
                i, SubtitleIssueKind.LONG_LINE,
                "الكتلة ${i + 1}: سطر طويل ($longestLine حرف)",
                "Cue ${i + 1}: Long line ($longestLine chars)"
            )
        }
        if (durMs > 0L) {
            val charCount = cleanText.replace(Regex("\\s+"), "").length
            val cps = charCount / (durMs / 1000.0)
            if (cps > maxCps) {
                fastCps++
                issues += SubtitleAuditIssue(
                    i, SubtitleIssueKind.FAST_CPS,
                    "الكتلة ${i + 1}: قراءة سريعة (${cps.toInt()} حرف/ث)",
                    "Cue ${i + 1}: Fast reading (${cps.toInt()} chars/s)"
                )
            }
        }
    }
    val penalty = (issues.size * 12).coerceAtMost(90)
    return SubtitleAuditSummary(
        cueCount = cues.size,
        issues = issues,
        overlapCount = overlaps,
        longLineCount = longLines,
        fastCpsCount = fastCps,
        healthPercent = (100 - penalty).coerceIn(10, 100)
    )
}

/** Wraps long subtitle lines cleanly on word boundaries without breaking Arabic words. */
fun wrapSubtitleLines(text: String, maxCharsPerLine: Int = 42): String {
    val result = mutableListOf<String>()
    text.replace("\r\n", "\n").lines().forEach { rawLine ->
        val line = rawLine.trim()
        if (line.isEmpty()) return@forEach
        if (line.length <= maxCharsPerLine) {
            result += line
        } else {
            val words = line.split(Regex("\\s+"))
            var current = StringBuilder()
            for (w in words) {
                if (current.isEmpty()) {
                    current.append(w)
                } else if (current.length + 1 + w.length <= maxCharsPerLine) {
                    current.append(' ').append(w)
                } else {
                    result += current.toString()
                    current = StringBuilder(w)
                }
            }
            if (current.isNotEmpty()) result += current.toString()
        }
    }
    return result.joinToString("\n")
}

/**
 * Pure one-tap SRT repair: removes empty cues, fixes reversed ranges,
 * resolves overlaps with a 40ms gap, enforces minimum readable duration,
 * and wraps overly long lines.
 */
fun autoFixSubtitles(
    srt: String,
    maxCharsPerLine: Int = 42,
    minGapMs: Long = 40L,
    minDurationMs: Long = 900L
): Pair<String, Int> {
    val (rawCues, _) = parseSrt(srt)
    if (rawCues.isEmpty()) return srt to 0
    val sorted = rawCues
        .mapNotNull { cue ->
            val t = cue.text.trim()
            if (t.isEmpty()) null else cue.copy(text = t)
        }
        .sortedBy { it.startMs }
    if (sorted.isEmpty()) return "" to rawCues.size

    var fixes = rawCues.size - sorted.size
    val fixed = ArrayList<SubtitleCue>(sorted.size)
    for (cue in sorted) {
        var start = max(0L, cue.startMs)
        var end = cue.endMs
        if (end <= start) {
            end = start + max(minDurationMs, 1500L)
            fixes++
        }
        val prev = fixed.lastOrNull()
        if (prev != null && start < prev.endMs + minGapMs) {
            val targetStart = prev.endMs + minGapMs
            // Shift forward cleanly without shrinking below minDurationMs
            val origDur = max(minDurationMs, end - start)
            start = targetStart
            end = start + origDur
            fixes++
        }
        if (end - start < minDurationMs) {
            end = start + minDurationMs
            fixes++
        }
        val wrapped = wrapSubtitleLines(cue.text, maxCharsPerLine)
        if (wrapped != cue.text) fixes++
        fixed += SubtitleCue(startMs = start, endMs = end, text = wrapped)
    }

    val sb = StringBuilder()
    fixed.forEachIndexed { idx, c ->
        if (idx > 0) sb.append("\n\n")
        sb.append(idx + 1).append('\n')
        sb.append(formatSrtTimeMs(c.startMs)).append(" --> ").append(formatSrtTimeMs(c.endMs)).append('\n')
        sb.append(c.text)
    }
    return sb.toString() to fixes
}

private fun formatSrtTimeMs(ms: Long): String {
    val safe = max(0L, ms)
    val h = safe / 3_600_000L
    val m = (safe % 3_600_000L) / 60_000L
    val s = (safe % 60_000L) / 1_000L
    val millis = safe % 1_000L
    return String.format(java.util.Locale.US, "%02d:%02d:%02d,%03d", h, m, s, millis)
}

/** Computes a quick normalized peak summary for safe UI badge display. */
fun averageEnvelopeLevel(envelope: FloatArray): Float {
    if (envelope.isEmpty()) return 0f
    var sum = 0.0
    var count = 0
    for (v in envelope) {
        if (v.isFinite()) {
            sum += abs(v)
            count++
        }
    }
    return if (count == 0) 0f else (sum / count).toFloat()
}
