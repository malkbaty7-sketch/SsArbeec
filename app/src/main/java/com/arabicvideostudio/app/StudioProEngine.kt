package com.arabicvideostudio.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.common.OverlaySettings
import androidx.media3.effect.RgbMatrix
import androidx.media3.effect.StaticOverlaySettings
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// ---------------------------------------------------------------------------
// StudioProEngine — Real offline cinematic video & editing services:
//  1) Word-by-word Karaoke subtitle highlight timing (weighted by Arabic length)
//  2) Cinematic Color Grading presets + real Media3 RgbMatrix 4x4 export filter
//  3) YouTube Chapters generator (guaranteed 00:00 start)
//  4) Platform Safe-Zones geometry & overlap checker (9:16 & 16:9)
//  5) Real RMS-based Auto-Loudness normalization calculator
//  6) Intro / Outro Title Slate Bitmap generator & Media3 Overlay
//  7) Real Split Scene at Playhead
//  8) Smart Multi-Platform Repurpose (16:9 <-> 9:16 clone)
// ---------------------------------------------------------------------------

// --- 1) Karaoke / Kinetic Subtitle Timing ----------------------------------

data class WordHighlightRange(
    val startChar: Int,
    val endChar: Int,
    val word: String
)

/**
 * Computes the currently spoken word character span inside [text] for [nowMs]
 * between [cueStartMs] and [cueEndMs], weighted by word length so longer Arabic
 * words naturally hold proportionally longer.
 */
fun activeWordRange(
    text: String,
    cueStartMs: Long,
    cueEndMs: Long,
    nowMs: Long
): WordHighlightRange? {
    if (text.isBlank() || cueEndMs <= cueStartMs) return null
    val matches = Regex("\\S+").findAll(text).toList()
    if (matches.isEmpty()) return null
    val progress = ((nowMs - cueStartMs).toFloat() / (cueEndMs - cueStartMs).toFloat())
        .coerceIn(0f, 0.9999f)
    val weights = matches.map { max(1, it.value.length) }
    val totalWeight = weights.sum().coerceAtLeast(1)
    val target = progress * totalWeight
    var acc = 0f
    matches.forEachIndexed { idx, m ->
        acc += weights[idx]
        if (target < acc || idx == matches.lastIndex) {
            return WordHighlightRange(m.range.first, m.range.last + 1, m.value)
        }
    }
    return null
}

// --- 2) Cinematic Color Grading Presets & Real Media3 RgbMatrix ------------

data class ColorGradePreset(
    val id: String,
    val labelAr: String,
    val labelEn: String,
    val brightness: Float,
    val contrast: Float,
    val saturation: Float,
    val rMult: Float,
    val gMult: Float,
    val bMult: Float,
    val swatchHex: Long
)

val studioColorGradePresets: List<ColorGradePreset> = listOf(
    ColorGradePreset("none", "طبيعي", "Natural", 0f, 1f, 1f, 1f, 1f, 1f, 0xFF94A3B8),
    ColorGradePreset("yemeni_gold", "ذهبي يمني", "Yemeni Gold", 0.04f, 1.08f, 1.15f, 1.09f, 1.01f, 0.87f, 0xFFD97706),
    ColorGradePreset("doc_cool", "وثائقي بارد", "Doc Cool", -0.02f, 1.12f, 0.88f, 0.92f, 0.99f, 1.10f, 0xFF0284C7),
    ColorGradePreset("warm_cinema", "سينمائي دافئ", "Warm Cinema", 0.02f, 1.10f, 1.08f, 1.07f, 0.98f, 0.90f, 0xFFEA580C),
    ColorGradePreset("high_contrast", "تباين عالٍ", "High Contrast", -0.03f, 1.24f, 1.12f, 1.02f, 1.02f, 1.02f, 0xFF475569),
    ColorGradePreset("noir", "كلاسيكي أبيض وأسود", "Noir B&W", 0f, 1.20f, 0.0f, 1f, 1f, 1f, 0xFF1E293B),
    ColorGradePreset("midnight", "ليلي أزرق", "Midnight Blue", -0.05f, 1.10f, 0.92f, 0.86f, 0.95f, 1.14f, 0xFF1D4ED8)
)

fun colorGradeById(id: String): ColorGradePreset =
    studioColorGradePresets.firstOrNull { it.id == id } ?: studioColorGradePresets.first()

/** Builds a column-major 4x4 RGBA transform matrix for Media3 RgbMatrix. */
fun colorGradeMatrix4x4(preset: ColorGradePreset): FloatArray {
    val s = preset.saturation.coerceIn(0f, 2f)
    val c = preset.contrast.coerceIn(0.4f, 2f)
    val b = preset.brightness.coerceIn(-0.5f, 0.5f)
    val invS = 1f - s
    // Rec. 709 luminance weights
    val lr = 0.2126f * invS
    val lg = 0.7152f * invS
    val lb = 0.0722f * invS
    val bias = (0.5f * (1f - c) + b).coerceIn(-1f, 1f)

    // Column-major 4x4 for OpenGL ES
    return floatArrayOf(
        (lr + s) * c * preset.rMult, lg * c * preset.gMult, lb * c * preset.bMult, 0f,
        lr * c * preset.rMult, (lg + s) * c * preset.gMult, lb * c * preset.bMult, 0f,
        lr * c * preset.rMult, lg * c * preset.gMult, (lb + s) * c * preset.bMult, 0f,
        bias, bias, bias, 1f
    )
}

/** Real Media3 RgbMatrix effect applied during MP4 export. */
@androidx.annotation.OptIn(UnstableApi::class)
class ColorGradeEffect(private val preset: ColorGradePreset) : RgbMatrix {
    private val matrix = colorGradeMatrix4x4(preset)
    override fun getMatrix(presentationTimeUs: Long, useHdr: Boolean): FloatArray = matrix
    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean = preset.id == "none"
}

/** Applies a cinematic grade's tonal parameters across all project scenes cleanly. */
fun applyColorGradeToScenes(project: VideoProject, presetId: String): VideoProject {
    val preset = colorGradeById(presetId)
    return project.copy(
        colorGradePreset = preset.id,
        scenes = project.scenes.map { s ->
            s.copy(
                brightness = preset.brightness.coerceIn(-1f, 1f),
                contrast = preset.contrast.coerceIn(0f, 2f),
                saturation = preset.saturation.coerceIn(0f, 2f)
            )
        }
    )
}

// --- 3) YouTube Chapters Generator -----------------------------------------

fun formatChapterTimestamp(totalSec: Int): String {
    val safe = max(0, totalSec)
    val h = safe / 3600
    val m = (safe % 3600) / 60
    val s = safe % 60
    return if (h > 0) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}

/** Generates valid YouTube chapter lines starting at 00:00 from scenes and timeline markers. */
fun generateYouTubeChapters(project: VideoProject): String {
    val markers = parseTimelineMarkers(project.timelineMarkersJson)
    if (project.scenes.isEmpty() && markers.isEmpty()) return ""
    val sceneLines = mutableListOf<Pair<Int, String>>()
    var cursorSec = 0
    project.scenes.forEachIndexed { idx, scene ->
        val cleanTitle = scene.title
            .replace(Regex("[\\r\\n]+"), " ")
            .trim()
            .ifBlank { if (idx == 0) "المقدمة" else "المشهد ${idx + 1}" }
            .take(60)
        sceneLines += cursorSec to cleanTitle
        cursorSec += scene.duration.coerceAtLeast(1)
    }
    return mergeMarkersIntoChapters(sceneLines, markers)
}

/** Builds a ready-to-paste title + excerpt + chapters + hashtags publish kit. */
fun generatePublishKit(project: VideoProject): String {
    val title = project.title.trim().ifBlank { "استوديو الفيديو العربي" }
    val chapters = generateYouTubeChapters(project)
    val excerpt = project.narration.trim()
        .replace(Regex("\\s+"), " ")
        .take(180)
        .let { if (project.narration.trim().length > 180) "$it…" else it }
    val isVertical = project.platform.contains("9:16")
    val tags = buildList {
        if (isVertical) {
            add("#شورتس")
            add("#ريلز")
            add("#Shorts")
        } else {
            add("#يوتيوب")
            add("#فيديو")
        }
        val styleSlug = project.style.trim()
            .replace(Regex("[^\\p{L}\\p{N}]+"), "_")
            .trim('_')
            .take(20)
        if (styleSlug.isNotBlank()) add("#$styleSlug")
        add("#استوديو_الفيديو_العربي")
    }.distinct().joinToString(" ")

    return buildString {
        append(title)
        if (excerpt.isNotBlank()) {
            append("\n\n").append(excerpt)
        }
        if (chapters.isNotBlank()) {
            append("\n\nالفصول:\n").append(chapters)
        }
        append("\n\n").append(tags)
    }
}

// --- 4) Platform Safe Zones Geometry ---------------------------------------

data class PlatformSafeZone(
    val isVertical: Boolean,
    val labelAr: String,
    val labelEn: String,
    val topInsetFrac: Float,
    val bottomInsetFrac: Float,
    val endInsetFrac: Float,
    val subtitleDangerWarningAr: String?,
    val watermarkDangerWarningAr: String?
)

fun safeZoneForProject(project: VideoProject): PlatformSafeZone {
    val vertical = project.platform.contains("9:16") ||
        project.platform.contains("Shorts", ignoreCase = true) ||
        project.platform.contains("TikTok", ignoreCase = true) ||
        project.platform.contains("Reels", ignoreCase = true)
    val topInset = if (vertical) 0.14f else 0.08f
    val bottomInset = if (vertical) 0.22f else 0.12f
    val endInset = if (vertical) 0.16f else 0.06f

    val subWarn = when {
        vertical && project.subtitlePosition == "bottom" ->
            "الترجمة السفلية قريبة من منطقة وصف تيك توك/ريلز — يُنصح برفعها للوسط."
        vertical && project.subtitlePosition == "top" ->
            "الترجمة العلوية قد تقترب من شريط البحث في الشورتس."
        else -> null
    }
    val wmWarn = when {
        project.watermarkUri.isNotBlank() && vertical && project.watermarkPosition == "bottom_end" ->
            "الشعار أسفل اليمين قد يُغطى بأزرار الإعجاب والمشاركة — يُنصح بأعلى اليسار."
        else -> null
    }
    return PlatformSafeZone(
        isVertical = vertical,
        labelAr = if (vertical) "عمودي 9:16 (TikTok / Reels / Shorts)" else "أفقي 16:9 (YouTube)",
        labelEn = if (vertical) "Vertical 9:16 (TikTok/Reels/Shorts)" else "Landscape 16:9 (YouTube)",
        topInsetFrac = topInset,
        bottomInsetFrac = bottomInset,
        endInsetFrac = endInset,
        subtitleDangerWarningAr = subWarn,
        watermarkDangerWarningAr = wmWarn
    )
}

// --- 5) Real RMS Auto-Loudness Normalization -------------------------------

data class LoudnessNormalizationResult(
    val currentRms: Float,
    val suggestedGain: Float,
    val deltaDb: Float,
    val clampedVolume: Float
)

/**
 * Computes a safe linear gain multiplier from actual speech/audio RMS bins
 * (ignoring near-silent noise frames so pauses don't skew loudness downward).
 */
fun computeNormalizationGain(
    rmsEnvelope: FloatArray,
    currentVolume: Float = 1f,
    targetRms: Float = 0.20f,
    maxGain: Float = 1.5f,
    minGain: Float = 0.4f
): LoudnessNormalizationResult {
    val active = rmsEnvelope.filter { it.isFinite() && it > 0.015f }
    if (active.isEmpty()) {
        return LoudnessNormalizationResult(0f, 1f, 0f, currentVolume.coerceIn(0.1f, 1.5f))
    }
    val meanRms = (active.sumOf { it.toDouble() } / active.size).toFloat().coerceAtLeast(0.005f)
    val rawGain = (targetRms / meanRms).coerceIn(minGain, maxGain)
    val nextVol = (currentVolume * rawGain).coerceIn(0.1f, 1.5f)
    val effectiveGain = if (currentVolume > 0.01f) nextVol / currentVolume else 1f
    val db = (20.0 * kotlin.math.log10(effectiveGain.coerceAtLeast(0.01f).toDouble())).toFloat()
    return LoudnessNormalizationResult(meanRms, effectiveGain, db, nextVol)
}

// --- 6) Intro / Outro Title Slate Bitmap Generator & Overlay ---------------

/** Renders a clean cinematic Arabic/English title slate Bitmap safely off-UI. */
fun renderTitleSlateBitmap(
    width: Int,
    height: Int,
    title: String,
    subtitle: String,
    isOutro: Boolean,
    typeface: Typeface? = null
): Bitmap {
    val safeW = width.coerceIn(320, 1920)
    val safeH = height.coerceIn(320, 1920)
    val bmp = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)

    // Deep luxury dark gradient
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f, 0f, safeW.toFloat(), safeH.toFloat(),
            if (isOutro) intArrayOf(0xFF0F172A.toInt(), 0xFF1E1B4B.toInt(), 0xFF0C0A09.toInt())
            else intArrayOf(0xFF0B1120.toInt(), 0xFF1E293B.toInt(), 0xFF312E81.toInt()),
            null,
            Shader.TileMode.CLAMP
        )
    }
    canvas.drawRect(0f, 0f, safeW.toFloat(), safeH.toFloat(), bgPaint)

    // Subtle gold inner border
    val pad = min(safeW, safeH) * 0.06f
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = max(2f, min(safeW, safeH) * 0.005f)
        color = 0xAAD4AF37.toInt()
    }
    canvas.drawRoundRect(
        RectF(pad, pad, safeW - pad, safeH - pad),
        pad * 0.5f, pad * 0.5f, borderPaint
    )

    val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        textSize = min(safeW, safeH) * 0.085f
        isFakeBoldText = true
        if (typeface != null) this.typeface = typeface
    }
    val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFDE68A.toInt()
        textSize = min(safeW, safeH) * 0.044f
        if (typeface != null) this.typeface = typeface
    }

    val contentWidth = (safeW - pad * 3.2f).toInt().coerceAtLeast(100)
    val safeTitle = title.trim().ifBlank { if (isOutro) "شكراً للمشاهدة" else "استوديو الفيديو العربي" }
    val safeSub = subtitle.trim().ifBlank { if (isOutro) "لا تنسَ الإعجاب والمتابعة" else "إنتاج محلي احترافي" }

    val titleLayout = StaticLayout.Builder
        .obtain(safeTitle, 0, safeTitle.length, titlePaint, contentWidth)
        .setAlignment(Layout.Alignment.ALIGN_CENTER)
        .setMaxLines(3)
        .build()

    val subLayout = StaticLayout.Builder
        .obtain(safeSub, 0, safeSub.length, subPaint, contentWidth)
        .setAlignment(Layout.Alignment.ALIGN_CENTER)
        .setMaxLines(2)
        .build()

    val totalH = titleLayout.height + subLayout.height + pad * 0.6f
    val startY = (safeH - totalH) / 2f
    val startX = (safeW - contentWidth) / 2f

    canvas.save()
    canvas.translate(startX, startY)
    titleLayout.draw(canvas)
    canvas.translate(0f, titleLayout.height + pad * 0.6f)
    subLayout.draw(canvas)
    canvas.restore()

    return bmp
}

@androidx.annotation.OptIn(UnstableApi::class)
class TitleSlateOverlay(
    private val bitmap: Bitmap,
    private val totalDurationMs: Long,
    private val slateDurationMs: Long = 2_400L,
    private val isOutro: Boolean
) : BitmapOverlay() {
    private val invisible: OverlaySettings = StaticOverlaySettings.Builder()
        .setAlphaScale(0f)
        .build()

    override fun getBitmap(presentationTimeUs: Long): Bitmap = bitmap

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
        val tMs = presentationTimeUs / 1000L
        if (totalDurationMs <= slateDurationMs + 1000L) return invisible
        val alpha = if (!isOutro) {
            when {
                tMs > slateDurationMs -> 0f
                tMs > slateDurationMs - 550L -> ((slateDurationMs - tMs).toFloat() / 550f).coerceIn(0f, 1f)
                tMs < 250L -> (tMs.toFloat() / 250f).coerceIn(0f, 1f)
                else -> 1f
            }
        } else {
            val startOutro = totalDurationMs - slateDurationMs
            when {
                tMs < startOutro -> 0f
                tMs < startOutro + 550L -> ((tMs - startOutro).toFloat() / 550f).coerceIn(0f, 1f)
                else -> 1f
            }
        }
        if (alpha <= 0.01f) return invisible
        return StaticOverlaySettings.Builder()
            .setAlphaScale(alpha)
            .build()
    }
}

// --- 7) Real Split Scene at Playhead ---------------------------------------

/**
 * Splits the scene covering [targetSec] cleanly into two adjacent scenes.
 * Preserves all media/style settings and gives the new half a fresh UUID.
 */
fun splitSceneAtSecond(project: VideoProject, targetSec: Int): Pair<VideoProject, Int?> {
    if (project.scenes.isEmpty()) return project to null
    var acc = 0
    project.scenes.forEachIndexed { idx, scene ->
        val dur = scene.duration.coerceAtLeast(1)
        val sceneEnd = acc + dur
        if (targetSec in acc until sceneEnd) {
            if (dur < 2) return project to null
            val firstDur = (targetSec - acc).coerceIn(1, dur - 1)
            val secondDur = dur - firstDur
            val first = scene.copy(duration = firstDur)
            val second = scene.copy(
                id = UUID.randomUUID().toString(),
                title = (scene.title.ifBlank { "مشهد ${idx + 1}" }) + " (2)",
                duration = secondDur,
                trimStartSec = scene.trimStartSec + if (scene.videoUri.isNotBlank()) firstDur.toFloat() else 0f
            )
            val nextScenes = project.scenes.toMutableList().apply {
                this[idx] = first
                add(idx + 1, second)
            }
            return project.copy(scenes = nextScenes, updatedAt = System.currentTimeMillis()) to (idx + 1)
        }
        acc = sceneEnd
    }
    return project to null
}

// --- 8) Smart Multi-Platform Repurpose (16:9 <-> 9:16) ---------------------

/**
 * Creates a brand-new cloned project adapted for [targetPlatform] without
 * modifying or destroying the original project.
 */
fun repurposeProjectPlatform(
    source: VideoProject,
    targetPlatform: String
): VideoProject {
    val goingVertical = targetPlatform.contains("9:16") ||
        targetPlatform.contains("Shorts", ignoreCase = true) ||
        targetPlatform.contains("TikTok", ignoreCase = true)
    val maxLineChars = if (goingVertical) 24 else 42
    val (rewrappedSrt, _) = if (source.subtitlesSrt.isNotBlank()) {
        autoFixSubtitles(source.subtitlesSrt, maxCharsPerLine = maxLineChars)
    } else "" to 0
    val suffix = if (goingVertical) " — شورتس 9:16" else " — يوتيوب 16:9"
    return source.copy(
        id = UUID.randomUUID().toString(),
        title = (source.title.trim().ifBlank { "فيديو" } + suffix).take(80),
        platform = targetPlatform,
        resolution = "1080",
        subtitlesSrt = rewrappedSrt,
        subtitleStyleMode = if (goingVertical) "karaoke" else source.subtitleStyleMode,
        subtitlePosition = if (goingVertical) "center" else "bottom",
        watermarkPosition = if (goingVertical) "top_start" else source.watermarkPosition,
        scenes = source.scenes.map { s -> s.copy(id = UUID.randomUUID().toString()) },
        updatedAt = System.currentTimeMillis()
    )
}
