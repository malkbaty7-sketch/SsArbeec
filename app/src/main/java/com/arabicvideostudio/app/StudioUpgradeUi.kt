package com.arabicvideostudio.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.TipsAndUpdates
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.max

// ---------------------------------------------------------------------------
// StudioUpgradeUi — Liquid Glass 3D Compose cards for all upgraded modules.
// Every IO/decoding action runs on Dispatchers.IO with safe fallbacks so UI
// stays silky-smooth and crash-free across Android 8.0–15+.
// ---------------------------------------------------------------------------

/** Compact editor Undo / Redo bar with >= 48.dp touch targets. */
@Composable
fun EditorUndoRedoBar(
    canUndo: Boolean,
    canRedo: Boolean,
    undoCount: Int,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        highlighted = false
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Default.Timeline,
                    contentDescription = null,
                    tint = StudioPalette.tokens.accentDeep,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (undoCount > 0) {
                        tr("سجل التعديلات ($undoCount)", "Edit history ($undoCount)")
                    } else {
                        tr("جاهز للتراجع والإعادة", "Undo & Redo ready")
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(
                    onClick = onUndo,
                    enabled = canUndo,
                    modifier = Modifier.testTag("editor_undo_button")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Undo,
                        contentDescription = tr("تراجع", "Undo"),
                        modifier = Modifier.size(22.dp)
                    )
                }
                IconButton(
                    onClick = onRedo,
                    enabled = canRedo,
                    modifier = Modifier.testTag("editor_redo_button")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Redo,
                        contentDescription = tr("إعادة", "Redo"),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

/** Bundled Arabic subtitle font picker + live audit + one-tap auto-fix. */
@Composable
fun SubtitleFontAndAuditCard(
    project: VideoProject,
    onChange: (VideoProject) -> Unit,
    onMessage: (String) -> Unit
) {
    val audit = remember(project.subtitlesSrt) { auditSubtitles(project.subtitlesSrt) }
    var showIssues by remember { mutableStateOf(false) }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        highlighted = audit.issues.isNotEmpty()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Default.TextFields,
                        contentDescription = null,
                        tint = StudioPalette.tokens.accentDeep
                    )
                    Column {
                        Text(
                            tr("الخط العربي وجودة الترجمة", "Arabic Font & Subtitle Audit"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            if (audit.cueCount == 0) {
                                tr("اختر خطًا مضمّنًا يعمل دون إنترنت", "Pick an offline bundled Arabic font")
                            } else {
                                tr(
                                    "الصحة: ${audit.healthPercent}% • ${audit.cueCount} سطر • ${audit.issues.size} ملاحظة",
                                    "Health: ${audit.healthPercent}% • ${audit.cueCount} cues • ${audit.issues.size} issues"
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (audit.issues.isNotEmpty()) {
                    IconButton(
                        onClick = { showIssues = !showIssues },
                        modifier = Modifier.testTag("subtitle_audit_expand_button")
                    ) {
                        Icon(
                            if (showIssues) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = tr("عرض الملاحظات", "Toggle issues")
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                studioFontOptions.forEach { font ->
                    val selected = project.subtitleFontId == font.id
                    FilterChip(
                        selected = selected,
                        onClick = {
                            onChange(project.copy(subtitleFontId = font.id))
                            onMessage(tr("تم اختيار خط ${font.labelAr} للترجمة والحرق", "Selected ${font.labelEn} font"))
                        },
                        label = {
                            Text(
                                text = tr(font.labelAr, font.labelEn),
                                fontFamily = StudioFontRegistry.fontFamilyFor(font.id),
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("subtitle_font_chip_${font.id}")
                    )
                }
            }

            // Live font preview strip
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = Color(0xCC111827)
            ) {
                Text(
                    text = StudioFontRegistry.optionById(project.subtitleFontId).sample,
                    fontFamily = StudioFontRegistry.fontFamilyFor(project.subtitleFontId),
                    color = when (project.subtitleColor) {
                        "yellow" -> Color.Yellow
                        "cyan" -> Color.Cyan
                        else -> Color.White
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                )
            }

            val canGenerateSrt = remember(project.subtitlesSrt, project.narration, project.scenes) {
                project.subtitlesSrt.isBlank() &&
                    (project.narration.isNotBlank() || project.scenes.any { it.voiceText.isNotBlank() })
            }
            if (canGenerateSrt) {
                Button(
                    onClick = {
                        val generated = generateSrtFromProject(project)
                        if (generated.isNotBlank()) {
                            onChange(project.copy(subtitlesSrt = generated))
                            onMessage(tr("وُلّدت ترجمة SRT متزامنة وملفوفة تلقائياً", "Generated wrapped SRT subtitles"))
                        } else {
                            onMessage(tr("أضف نصاً للراوي أو للمشاهد أولاً", "Add narration or scene text first"))
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("generate_srt_from_project_button")
                ) {
                    Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr("توليد ترجمة SRT تلقائياً من النص", "Auto-Generate SRT from Script"))
                }
            }

            if (audit.cueCount > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (audit.issues.isEmpty()) Icons.Default.CheckCircle else Icons.Default.Warning,
                        contentDescription = null,
                        tint = if (audit.issues.isEmpty()) Color(0xFF15803D) else Color(0xFFB45309)
                    )
                    Text(
                        text = if (audit.issues.isEmpty()) {
                            tr("الترجمة متوازنة ومريحة للقراءة", "Subtitles are balanced and readable")
                        } else {
                            tr(
                                "تداخل: ${audit.overlapCount} • طويل: ${audit.longLineCount} • سريع: ${audit.fastCpsCount}",
                                "Overlaps: ${audit.overlapCount} • Long: ${audit.longLineCount} • Fast: ${audit.fastCpsCount}"
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    if (audit.issues.isNotEmpty()) {
                        Button(
                            onClick = {
                                val (fixed, count) = autoFixSubtitles(project.subtitlesSrt)
                                onChange(project.copy(subtitlesSrt = fixed))
                                onMessage(
                                    if (count > 0) tr("تم إصلاح $count ملاحظة في الترجمة تلقائيًا", "Auto-fixed $count subtitle issues")
                                    else tr("الترجمة سليمة بالفعل", "Subtitles are already clean")
                                )
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("subtitle_autofix_button")
                        ) {
                            Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr("إصلاح تلقائي", "Auto-fix"))
                        }
                    }
                }
            }

            AnimatedVisibility(visible = showIssues && audit.issues.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    audit.issues.take(8).forEach { issue ->
                        Text(
                            text = "• " + tr(issue.messageAr, issue.messageEn),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/** Real decoded audio waveform bars, Sidechain ducking toggle, & silence auto-trim. */
@Composable
fun AudioWaveformDuckingCard(
    project: VideoProject,
    onChange: (VideoProject) -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var peaks by remember(project.narrationAudioUri) { mutableStateOf<List<Float>>(emptyList()) }
    var trimHint by remember(project.narrationAudioUri) { mutableStateOf<SilenceTrimSuggestion?>(null) }
    var loading by remember(project.narrationAudioUri) { mutableStateOf(false) }

    LaunchedEffect(project.narrationAudioUri) {
        if (project.narrationAudioUri.isBlank()) {
            peaks = emptyList()
            trimHint = null
            return@LaunchedEffect
        }
        loading = true
        val pair = withContext(Dispatchers.IO) {
            runCatching {
                val env = AudioEnvelopeCache.extractRmsEnvelope(context, project.narrationAudioUri)
                computeWaveformPeaks(env, bars = 68) to detectSilenceTrim(env)
            }.getOrDefault(emptyList<Float>() to null)
        }
        peaks = pair.first
        trimHint = pair.second
        loading = false
    }

    val accent = StudioPalette.tokens.accentDeep
    val muted = MaterialTheme.colorScheme.outlineVariant

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        highlighted = project.smartSidechainDuck && project.ducking
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.GraphicEq, contentDescription = null, tint = accent)
                Column {
                    Text(
                        tr("الموجة الصوتية والخفض الذكي (Sidechain)", "Waveform & Smart Sidechain"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        if (project.narrationAudioUri.isBlank()) {
                            tr("أضف تعليقًا صوتيًا لعرض الموجة وقص الصمت", "Attach narration to see real waveform & trim")
                        } else if (loading) {
                            tr("جارٍ تحليل الموجة الصوتية في الخلفية…", "Analyzing audio waveform…")
                        } else if (peaks.isNotEmpty()) {
                            tr("تم تحليل الموجة فعليًا — جاهز للخفض الذكي", "Real waveform ready for Sidechain ducking")
                        } else {
                            tr("تعذر تحليل الملف محليًا — سيعمل الخفض الثابت كبديل", "Fallback to flat ducking for this audio")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (peaks.isNotEmpty()) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    val count = peaks.size
                    val step = size.width / max(1, count)
                    val barW = max(2f, step * 0.62f)
                    val midY = size.height / 2f
                    peaks.forEachIndexed { idx, p ->
                        val h = max(4f, size.height * p.coerceIn(0.06f, 1f))
                        val x = idx * step + (step - barW) / 2f
                        drawRoundRect(
                            color = if (p > 0.25f) accent else muted,
                            topLeft = Offset(x, midY - h / 2f),
                            size = Size(barW, h),
                            cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        tr("خفض ذكي للموسيقى أثناء الكلام فقط", "Smart speech-triggered ducking"),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        tr(
                            "يرفع الموسيقى في الوقفات ويخفضها عند صوت الراوي تلقائيًا",
                            "Follows real narration loudness instead of flat lowering"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = project.smartSidechainDuck,
                    onCheckedChange = { enabled ->
                        onChange(project.copy(smartSidechainDuck = enabled, ducking = if (enabled) true else project.ducking))
                        onMessage(
                            if (enabled) tr("تم تفعيل الخفض الذكي Sidechain للتصدير", "Smart Sidechain ducking enabled")
                            else tr("تم الرجوع للخفض الثابت التقليدي", "Switched to standard flat ducking")
                        )
                    },
                    modifier = Modifier.testTag("smart_sidechain_switch")
                )
            }

            trimHint?.takeIf { it.hasUsefulTrim }?.let { hint ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            tr(
                                "صمت مكتشف: ${String.format(Locale.US, "%.1f", hint.leadingSilenceSec)}ث بداية • ${String.format(Locale.US, "%.1f", hint.trailingSilenceSec)}ث نهاية",
                                "Silence found: ${String.format(Locale.US, "%.1f", hint.leadingSilenceSec)}s start • ${String.format(Locale.US, "%.1f", hint.trailingSilenceSec)}s end"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            onChange(
                                project.copy(
                                    narrationTrimStartSec = hint.startTrimSec,
                                    narrationTrimEndSec = hint.endTrimSec
                                )
                            )
                            onMessage(tr("تم تطبيق قص الصمت التلقائي على الراوي", "Auto-trimmed narration silence"))
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("auto_trim_silence_button")
                    ) {
                        Icon(Icons.Default.ContentCut, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("قص الصمت", "Auto-trim"))
                    }
                }
            }
        }
    }
}

/** Interactive multi-track timeline scrubber (video + narration + music + subtitles). */
@Composable
fun InteractiveMultiTrackTimelineCard(
    project: VideoProject,
    onJumpToScene: (Int) -> Unit,
    onSplitProject: ((VideoProject, Int) -> Unit)? = null,
    onTrimActiveScene: ((VideoProject) -> Unit)? = null,
    onAddMarker: ((VideoProject, Int) -> Unit)? = null
) {
    val context = LocalContext.current
    val totalSec = remember(project.scenes) { project.scenes.sumOf { it.duration }.coerceAtLeast(1) }
    var scrubProgress by remember(project.id) { mutableFloatStateOf(0f) }
    val cues = remember(project.subtitlesSrt) { parseSrt(project.subtitlesSrt).first }
    val currentSec = (scrubProgress * totalSec).toInt()
    val activeSceneIndex = remember(project.scenes, currentSec) {
        sceneIndexAtMs(project.scenes, currentSec * 1000L)
    }

    // Real narration waveform peaks decoded off the main thread
    var waveformPeaks by remember(project.narrationAudioUri) { mutableStateOf<List<Float>>(emptyList()) }
    LaunchedEffect(project.narrationAudioUri) {
        waveformPeaks = if (project.narrationAudioUri.isBlank()) {
            emptyList()
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    val env = AudioEnvelopeCache.extractRmsEnvelope(context, project.narrationAudioUri)
                    computeWaveformPeaks(env, 56)
                }.getOrDefault(emptyList())
            }
        }
    }

    // Softly cached small scene thumbnails for Track 1 strip
    val sceneThumbsKey = remember(project.scenes) { project.scenes.joinToString("|") { "${it.id}:${it.imageUri}" } }
    var sceneThumbs by remember(sceneThumbsKey) { mutableStateOf<Map<String, Bitmap>>(emptyMap()) }
    LaunchedEffect(sceneThumbsKey) {
        val loaded = withContext(Dispatchers.IO) {
            val map = LinkedHashMap<String, Bitmap>()
            project.scenes.take(12).forEach { scene ->
                val uriStr = scene.imageUri
                if (uriStr.isBlank()) return@forEach
                val bmp = runCatching {
                    val uri = Uri.parse(uriStr)
                    val stream = when (uri.scheme) {
                        "file" -> {
                            val path = uri.path ?: return@runCatching null
                            val f = File(path)
                            if (isFileInsideDir(f, context.filesDir) || isFileInsideDir(f, context.cacheDir)) {
                                f.inputStream()
                            } else null
                        }
                        "content" -> context.contentResolver.openInputStream(uri)
                        else -> null
                    }
                    stream?.use {
                        val opts = BitmapFactory.Options().apply { inSampleSize = 8 }
                        BitmapFactory.decodeStream(it, null, opts)
                    }
                }.getOrNull()
                if (bmp != null) map[scene.id] = bmp
            }
            map
        }
        sceneThumbs = loaded
    }

    val primaryTrack = StudioPalette.tokens.accentDeep
    val narrationTrack = Color(0xFF0EA5E9)
    val musicTrack = Color(0xFF10B981)
    val subTrack = Color(0xFFF59E0B)

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Timeline, contentDescription = null, tint = primaryTrack)
                    Text(
                        tr("تايملاين متعدد المسارات", "Multi-Track Timeline"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    "${formatDuration(currentSec)} / ${formatDuration(totalSec)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (project.scenes.isEmpty()) {
                Text(
                    tr("أضف مشهدًا واحدًا على الأقل لعرض المسارات", "Add a scene to view tracks"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                // Visual multi-track Canvas
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(94.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                        .padding(6.dp)
                ) {
                    val sceneTrackH = 22.dp.toPx()
                    val trackH = 14.dp.toPx()
                    val gap = 6.dp.toPx()

                    // Track 1: Scenes (color blocks + small thumbnail strips when available)
                    var xCursor = 0f
                    project.scenes.forEachIndexed { idx, s ->
                        val frac = s.duration.coerceAtLeast(1).toFloat() / totalSec
                        val w = (size.width * frac).coerceAtLeast(4f)
                        val blockW = (w - 2f).coerceAtLeast(2f)
                        val tone = if (idx == activeSceneIndex) primaryTrack
                        else if (idx % 2 == 0) primaryTrack.copy(alpha = 0.55f)
                        else primaryTrack.copy(alpha = 0.36f)
                        drawRoundRect(
                            color = tone,
                            topLeft = Offset(xCursor + 1f, 0f),
                            size = Size(blockW, sceneTrackH),
                            cornerRadius = CornerRadius(6f, 6f)
                        )
                        val thumb = sceneThumbs[s.id]
                        if (thumb != null && blockW >= 18f) {
                            runCatching {
                                drawImage(
                                    image = thumb.asImageBitmap(),
                                    dstOffset = IntOffset((xCursor + 2f).toInt(), 1),
                                    dstSize = IntSize((blockW - 2f).toInt().coerceAtLeast(1), (sceneTrackH - 2f).toInt().coerceAtLeast(1)),
                                    alpha = if (idx == activeSceneIndex) 0.92f else 0.6f
                                )
                            }
                        }
                        if (idx == activeSceneIndex) {
                            drawRoundRect(
                                color = Color.White,
                                topLeft = Offset(xCursor + 1f, 0f),
                                size = Size(blockW, sceneTrackH),
                                cornerRadius = CornerRadius(6f, 6f),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f)
                            )
                        }
                        xCursor += w
                    }

                    // Track 2: Narration with real decoded waveform bars
                    val y2 = sceneTrackH + gap
                    if (project.narrationAudioUri.isNotBlank() || project.voiceSegmentsJson.isNotBlank()) {
                        val startFrac = (project.narrationOffsetSec.toFloat() / totalSec).coerceIn(0f, 0.95f)
                        val startX = size.width * startFrac
                        val spanW = (size.width - startX).coerceAtLeast(8f)
                        drawRoundRect(
                            color = narrationTrack.copy(alpha = 0.25f),
                            topLeft = Offset(startX, y2),
                            size = Size(spanW, trackH),
                            cornerRadius = CornerRadius(6f, 6f)
                        )
                        if (waveformPeaks.isNotEmpty()) {
                            val step = spanW / waveformPeaks.size
                            val barW = max(2f, step * 0.62f)
                            val midY = y2 + trackH / 2f
                            waveformPeaks.forEachIndexed { idx, peak ->
                                val barH = max(2f, peak.coerceIn(0.08f, 1f) * (trackH - 2f))
                                drawRoundRect(
                                    color = narrationTrack,
                                    topLeft = Offset(startX + idx * step, midY - barH / 2f),
                                    size = Size(barW, barH),
                                    cornerRadius = CornerRadius(2f, 2f)
                                )
                            }
                        } else {
                            drawRoundRect(
                                color = narrationTrack.copy(alpha = 0.85f),
                                topLeft = Offset(startX, y2),
                                size = Size(spanW, trackH),
                                cornerRadius = CornerRadius(6f, 6f)
                            )
                        }
                    } else {
                        drawRoundRect(
                            color = Color.Gray.copy(alpha = 0.18f),
                            topLeft = Offset(0f, y2),
                            size = Size(size.width, trackH),
                            cornerRadius = CornerRadius(6f, 6f)
                        )
                    }

                    // Track 3: Music
                    val y3 = y2 + trackH + gap
                    drawRoundRect(
                        color = if (project.musicAudioUri.isNotBlank()) musicTrack.copy(alpha = 0.8f) else Color.Gray.copy(alpha = 0.18f),
                        topLeft = Offset(0f, y3),
                        size = Size(size.width, trackH),
                        cornerRadius = CornerRadius(6f, 6f)
                    )

                    // Track 4: Subtitles
                    val y4 = y3 + trackH + gap
                    if (cues.isEmpty()) {
                        drawRoundRect(
                            color = Color.Gray.copy(alpha = 0.18f),
                            topLeft = Offset(0f, y4),
                            size = Size(size.width, trackH),
                            cornerRadius = CornerRadius(6f, 6f)
                        )
                    } else {
                        cues.forEach { cue ->
                            val sx = ((cue.startMs / 1000f) / totalSec).coerceIn(0f, 1f) * size.width
                            val ex = ((cue.endMs / 1000f) / totalSec).coerceIn(0f, 1f) * size.width
                            drawRoundRect(
                                color = subTrack.copy(alpha = 0.9f),
                                topLeft = Offset(sx, y4),
                                size = Size((ex - sx).coerceAtLeast(3f), trackH),
                                cornerRadius = CornerRadius(4f, 4f)
                            )
                        }
                    }

                    // Timeline Marker pins (golden vertical tick + top diamond)
                    val tlMarkers = parseTimelineMarkers(project.timelineMarkersJson)
                    tlMarkers.forEach { m ->
                        val mx = (m.timeSec.toFloat() / totalSec).coerceIn(0f, 1f) * size.width
                        drawLine(
                            color = Color(0xFFF59E0B).copy(alpha = 0.85f),
                            start = Offset(mx, 0f),
                            end = Offset(mx, size.height),
                            strokeWidth = 2f
                        )
                        drawCircle(
                            color = Color(0xFFF59E0B),
                            radius = 5f,
                            center = Offset(mx, 5f)
                        )
                    }

                    // Playhead line
                    val px = (scrubProgress.coerceIn(0f, 1f)) * size.width
                    drawLine(
                        color = Color.White,
                        start = Offset(px, 0f),
                        end = Offset(px, size.height),
                        strokeWidth = 3f
                    )
                }

                Slider(
                    value = scrubProgress,
                    onValueChange = { scrubProgress = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("multitrack_timeline_slider")
                )

                val activeScene = project.scenes.getOrNull(activeSceneIndex)
                val activeTitle = activeScene?.title
                    ?.ifBlank { tr("مشهد ${activeSceneIndex + 1}", "Scene ${activeSceneIndex + 1}") }
                    ?: ""
                Text(
                    text = tr(
                        "المشهد عند المؤشر: $activeTitle (${activeScene?.duration ?: 0}ث)",
                        "At playhead: $activeTitle (${activeScene?.duration ?: 0}s)"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onTrimActiveScene != null && activeScene != null) {
                        OutlinedButton(
                            onClick = {
                                val nextDur = (activeScene.duration - 1).coerceIn(1, 120)
                                val updatedScenes = project.scenes.toMutableList().apply {
                                    this[activeSceneIndex] = activeScene.copy(duration = nextDur)
                                }
                                onTrimActiveScene(project.copy(scenes = updatedScenes))
                            },
                            enabled = activeScene.duration > 1,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("timeline_trim_minus_button")
                        ) {
                            Text(tr("−1ث", "−1s"))
                        }
                        OutlinedButton(
                            onClick = {
                                val nextDur = (activeScene.duration + 1).coerceIn(1, 120)
                                val updatedScenes = project.scenes.toMutableList().apply {
                                    this[activeSceneIndex] = activeScene.copy(duration = nextDur)
                                }
                                onTrimActiveScene(project.copy(scenes = updatedScenes))
                            },
                            enabled = activeScene.duration < 120,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("timeline_trim_plus_button")
                        ) {
                            Text(tr("+1ث", "+1s"))
                        }
                    }
                    if (onAddMarker != null) {
                        OutlinedButton(
                            onClick = {
                                val updated = addTimelineMarker(project, currentSec, "علامة ${formatChapterTimestamp(currentSec)}")
                                onAddMarker(updated, currentSec)
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("timeline_add_marker_button")
                        ) {
                            Text(tr("+ علامة", "+ Marker"))
                        }
                    }
                    if (onSplitProject != null) {
                        OutlinedButton(
                            onClick = {
                                val (updated, newIdx) = splitSceneAtSecond(project, currentSec)
                                if (newIdx != null) {
                                    onSplitProject(updated, newIdx)
                                }
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("timeline_split_scene_button")
                        ) {
                            Icon(Icons.Default.ContentCut, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr("قص", "Split"))
                        }
                    }
                    OutlinedButton(
                        onClick = { onJumpToScene(activeSceneIndex) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("timeline_jump_scene_button")
                    ) {
                        Text(tr("انتقال", "Open"))
                    }
                }
            }
        }
    }
}

/** Save & reuse custom style templates across video series. */
@Composable
fun CustomTemplatesCard(
    project: VideoProject,
    onApplyTemplate: (VideoProject) -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val store = remember { CustomTemplateStore(context) }
    var templates by remember { mutableStateOf(store.load()) }
    var nameInput by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }

    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Style, contentDescription = null, tint = StudioPalette.tokens.accentDeep)
                    Column {
                        Text(
                            tr("قوالبي المخصصة", "My Custom Templates"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            tr(
                                "${templates.size} قالب محفوظ — أعد استخدام أسلوبك بنقرة",
                                "${templates.size} saved — reuse your exact style in one tap"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) tr("طي", "Collapse") else tr("توسيع", "Expand")
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = nameInput,
                            onValueChange = { nameInput = it.take(48) },
                            singleLine = true,
                            label = { Text(tr("اسم القالب الجديد", "New template name")) },
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                val t = templateFromProject(project, nameInput)
                                templates = store.add(t)
                                nameInput = ""
                                onMessage(tr("حُفظ القالب «${t.name}» محليًا", "Saved template '${t.name}'"))
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("save_custom_template_button")
                        ) {
                            Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr("حفظ", "Save"))
                        }
                    }

                    templates.forEach { t ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                                .clickable {
                                    onApplyTemplate(applyTemplateToProject(project, t))
                                    onMessage(tr("طُبّق القالب «${t.name}»", "Applied template '${t.name}'"))
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(t.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${t.platform} • ${t.resolution}p • ${StudioFontRegistry.optionById(t.subtitleFontId).labelAr}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    templates = store.remove(t.id)
                                    onMessage(tr("حُذف القالب", "Template deleted"))
                                }
                            ) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = tr("حذف القالب", "Delete template"),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Safe Storage & Cache manager shown in Settings (never deletes projects). */
@Composable
fun StorageAndCacheCard(onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf<StudioStorageReport?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun refresh() {
        scope.launch {
            busy = true
            report = withContext(Dispatchers.IO) { StudioCacheManager.inspect(context) }
            busy = false
        }
    }

    LaunchedEffect(Unit) { refresh() }

    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Storage, contentDescription = null, tint = StudioPalette.tokens.accentDeep)
                    Column {
                        Text(
                            tr("إدارة التخزين والكاش", "Storage & Cache Manager"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            report?.let {
                                tr(
                                    "قابل للتنظيف: ${formatBytes(it.totalReclaimableBytes)} (المشاريع محمية 100%)",
                                    "Reclaimable: ${formatBytes(it.totalReclaimableBytes)} (projects untouched)"
                                )
                            } ?: tr("جارٍ حساب المساحة…", "Calculating storage…"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = { refresh() }, enabled = !busy) {
                    Icon(Icons.Default.Refresh, contentDescription = tr("تحديث", "Refresh"))
                }
            }

            report?.let { r ->
                Text(
                    tr(
                        "• فيديوهات التصدير المؤقتة: ${formatBytes(r.exportedVideosBytes)} (${r.exportedVideosCount})\n" +
                            "• كاش الصور والملفات: ${formatBytes(r.tempCacheBytes)}\n" +
                            "• التسجيلات الصوتية المؤقتة: ${formatBytes(r.recordingsBytes)} (${r.recordingsCount})",
                        "• Exported MP4 cache: ${formatBytes(r.exportedVideosBytes)} (${r.exportedVideosCount})\n" +
                            "• Temp media cache: ${formatBytes(r.tempCacheBytes)}\n" +
                            "• Temp recordings: ${formatBytes(r.recordingsBytes)} (${r.recordingsCount})"
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val n = withContext(Dispatchers.IO) { StudioCacheManager.clearTempCache(context) }
                                onMessage(tr("تم تنظيف $n عنصر من الكاش المؤقت", "Cleared $n temp cache items"))
                                refresh()
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("clear_temp_cache_button")
                    ) {
                        Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr("تنظيف الكاش", "Temp cache"))
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val n = withContext(Dispatchers.IO) { StudioCacheManager.clearExportedVideos(context) }
                                onMessage(tr("تم حذف $n فيديو مصدّر مؤقت", "Removed $n cached exports"))
                                refresh()
                            }
                        },
                        enabled = !busy && r.exportedVideosCount > 0,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("clear_exports_cache_button")
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr("حذف التصدير", "Exports"))
                    }
                }
            }
        }
    }
}

/** Smart live project diagnostics strip embedded inside AssistantHome (Studio50). */
@Composable
fun AssistantProjectInsightsCard(
    project: VideoProject,
    onJump: (String, EditorSection) -> Unit,
    onAutoPolish: ((AutoPolishResult) -> Unit)? = null
) {
    val insights = remember(project) { buildAssistantProjectInsights(project) }
    val readiness = remember(project) { computeStudioReadiness(project) }
    if (insights.isEmpty() && readiness.autoFixCount == 0) return

    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.TipsAndUpdates, contentDescription = null, tint = StudioPalette.tokens.accentDeep)
                    Text(
                        tr("تشخيص ذكي لـ «${project.title}»", "Smart check: ${project.title}"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    "${readiness.overallScore}%",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = StudioPalette.tokens.accentDeep
                )
            }
            insights.take(3).forEach { ins ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                        .clickable { onJump(project.id, ins.targetSection) }
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(ins.titleAr, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(ins.detailAr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        tr("فتح", "Open"),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = StudioPalette.tokens.accentDeep
                    )
                }
            }
            if (onAutoPolish != null && readiness.autoFixCount > 0) {
                Button(
                    onClick = {
                        val res = applyStudioAutoPolish(project)
                        if (res.changed) onAutoPolish(res)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("assistant_auto_polish_button")
                ) {
                    Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr("إصلاح تلقائي شامل (${readiness.autoFixCount})", "Auto-Polish All (${readiness.autoFixCount})"))
                }
            }
        }
    }
}

/** Connects Taif dialect & voice role straight to the project's TTS parameters. */
@Composable
fun TaifVoicePlanCard(
    project: VideoProject,
    dialect: TaifDialect,
    role: TaifVoiceRole,
    onApplyToProject: (VideoProject) -> Unit,
    onMessage: (String) -> Unit
) {
    val plan = remember(project.scenes, dialect.id, role.id) {
        taifVoicePlanForProject(project, dialect, role)
    }
    if (plan.isEmpty()) return

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.RecordVoiceOver, contentDescription = null, tint = StudioPalette.tokens.accentDeep)
                    Text(
                        tr("خطة الصوت للهجة «${dialect.labelAr}» (${plan.size} مشهد)", "TTS Voice Plan (${plan.size} scenes)"),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Text(
                plan.take(2).joinToString("\n") {
                    "• ${it.sceneTitle}: ${it.line.take(46)}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = {
                    val mappedScenes = project.scenes.mapIndexed { idx, s ->
                        val p = plan.getOrNull(idx) ?: return@mapIndexed s
                        s.copy(
                            voicePreset = p.presetId,
                            voiceText = s.voiceText.ifBlank { p.line }
                        )
                    }
                    onApplyToProject(
                        project.copy(
                            voicePreset = role.presetId,
                            voicePitch = role.pitch.coerceIn(0.5f, 2f),
                            voiceRate = role.rate.coerceIn(0.5f, 2f),
                            scenes = mappedScenes
                        )
                    )
                    onMessage(tr("رُبط صوت «${role.labelAr}» بجميع مشاهد المشروع", "Applied '${role.labelAr}' voice plan to all scenes"))
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("taif_apply_voice_plan_button")
            ) {
                Text(tr("تطبيق صوت «${role.labelAr}» على كل المشاهد", "Apply voice plan to all scenes"))
            }
        }
    }
}
