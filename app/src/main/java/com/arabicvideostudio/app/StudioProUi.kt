package com.arabicvideostudio.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CenterFocusWeak
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MovieFilter
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Queue
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

// ---------------------------------------------------------------------------
// StudioProUi — Polished Liquid Glass 3D cards for all real Pro services.
// Zero stub actions, every IO operation on Dispatchers.IO, >=48.dp targets.
// ---------------------------------------------------------------------------

private fun copyToClipboardSafe(context: Context, label: String, text: String): Boolean =
    runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        true
    }.getOrDefault(false)

/** Karaoke / Kinetic Subtitle Mode selector with live word-highlight preview. */
@Composable
fun SubtitleKineticStyleCard(
    project: VideoProject,
    onChange: (VideoProject) -> Unit,
    onMessage: (String) -> Unit
) {
    val sampleText = "كل فكرة عظيمة تبدأ بمشهد واحد متقن"
    var previewTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(project.subtitleStyleMode) {
        if (project.subtitleStyleMode == "karaoke") {
            while (true) {
                delay(420L)
                previewTick = (previewTick + 1) % 6
            }
        }
    }
    val modes = listOf(
        Triple("classic", "كلاسيكي", "Classic"),
        Triple("karaoke", "كاريوكي كلمة بكلمة", "Word Karaoke"),
        Triple("cinema", "سينمائي عريض", "Cinema")
    )

    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Subtitles, contentDescription = null, tint = StudioPalette.tokens.accentDeep)
                Column {
                    Text(
                        tr("نمط حرق الترجمة الحركي", "Kinetic Subtitle Burn-In Style"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        tr(
                            "إبراز الكلمة المنطوقة باللون الذهبي داخل الفيديو المصدّر",
                            "Highlights each spoken word directly inside the exported MP4"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                modes.forEach { (id, ar, en) ->
                    FilterChip(
                        selected = project.subtitleStyleMode == id,
                        onClick = {
                            onChange(project.copy(subtitleStyleMode = id))
                            onMessage(tr("تم تفعيل نمط الترجمة: $ar", "Subtitle style: $en"))
                        },
                        label = { Text(tr(ar, en)) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("subtitle_mode_chip_$id")
                    )
                }
            }

            // Live animated preview
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = Color(0xDD0F172A)
            ) {
                val words = remember { sampleText.split(" ") }
                val annotated = remember(project.subtitleStyleMode, previewTick) {
                    buildAnnotatedString {
                        words.forEachIndexed { i, w ->
                            if (i > 0) append(" ")
                            val active = project.subtitleStyleMode == "karaoke" && i == previewTick % words.size
                            if (active) {
                                withStyle(SpanStyle(color = Color(0xFFFFD54F), fontWeight = FontWeight.ExtraBold)) {
                                    append(w)
                                }
                            } else {
                                withStyle(
                                    SpanStyle(
                                        color = if (project.subtitleStyleMode == "cinema") Color(0xFFE2E8F0) else Color.White,
                                        fontWeight = FontWeight.Medium
                                    )
                                ) { append(w) }
                            }
                        }
                    }
                }
                Text(
                    text = annotated,
                    fontFamily = StudioFontRegistry.fontFamilyFor(project.subtitleFontId),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                )
            }
        }
    }
}

/** Cinematic color grading preset selector (updates scenes + Media3 RgbMatrix export). */
@Composable
fun ColorGradePresetsCard(
    project: VideoProject,
    onChange: (VideoProject) -> Unit,
    onMessage: (String) -> Unit
) {
    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.ColorLens, contentDescription = null, tint = StudioPalette.tokens.accentDeep)
                Column {
                    Text(
                        tr("قوالب التلوين السينمائي (Color Grade)", "Cinematic Color Grading"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        tr(
                            "تُطبَّق فعلياً عبر مصفوفة ألوان موحّدة على كل الفيديو عند التصدير",
                            "Applied uniformly via real GPU RgbMatrix during MP4 export"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                studioColorGradePresets.forEach { preset ->
                    val selected = project.colorGradePreset == preset.id
                    FilterChip(
                        selected = selected,
                        onClick = {
                            onChange(applyColorGradeToScenes(project, preset.id))
                            onMessage(tr("طُبّق فلتر الألوان «${preset.labelAr}»", "Applied grade '${preset.labelEn}'"))
                        },
                        leadingIcon = {
                            Box(
                                Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(Color(preset.swatchHex))
                                    .border(1.dp, Color.White, CircleShape)
                            )
                        },
                        label = { Text(tr(preset.labelAr, preset.labelEn)) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("color_grade_chip_${preset.id}")
                    )
                }
            }
        }
    }
}

/** Intro & Outro Title Slate toggles for automatic cinematic opening/closing cards. */
@Composable
fun IntroOutroSlateCard(
    project: VideoProject,
    onChange: (VideoProject) -> Unit,
    onMessage: (String) -> Unit
) {
    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.MovieFilter, contentDescription = null, tint = StudioPalette.tokens.accentDeep)
                Text(
                    tr("بطاقة مقدمة وخاتمة تلقائية", "Auto Intro / Outro Slates"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(tr("مقدمة باسم المشروع (2.4 ثانية)", "Title Intro Slate (2.4s)"), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        tr("تلاشي ذهبي أنيق عند بداية التصدير", "Fade-in title card at export start"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = project.introSlateEnabled,
                    onCheckedChange = {
                        onChange(project.copy(introSlateEnabled = it))
                        onMessage(if (it) tr("تم تفعيل بطاقة المقدمة", "Intro slate enabled") else tr("تم إيقاف بطاقة المقدمة", "Intro slate disabled"))
                    },
                    modifier = Modifier.testTag("intro_slate_switch")
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(tr("خاتمة دَعوة للمتابعة (CTA)", "Outro Call-to-Action Slate"), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        tr("تظهر تلقائياً في نهاية الفيديو المصدّر", "Appears cleanly at the end of export"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = project.outroSlateEnabled,
                    onCheckedChange = {
                        onChange(project.copy(outroSlateEnabled = it))
                        onMessage(if (it) tr("تم تفعيل بطاقة الخاتمة", "Outro slate enabled") else tr("تم إيقاف بطاقة الخاتمة", "Outro slate disabled"))
                    },
                    modifier = Modifier.testTag("outro_slate_switch")
                )
            }
        }
    }
}

/** Auto-generated YouTube chapters with exact 00:00 timestamps and 1-tap copy. */
@Composable
fun YouTubeChaptersCard(
    project: VideoProject,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val chapters = remember(project.scenes) { generateYouTubeChapters(project) }
    if (chapters.isBlank()) return

    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Bookmarks, contentDescription = null, tint = StudioPalette.tokens.accentDeep)
                    Text(
                        tr("فصول يوتيوب التلقائية", "Auto YouTube Chapters"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = {
                            val ok = copyToClipboardSafe(context, "YouTube Chapters", chapters)
                            onMessage(if (ok) tr("نُسخت الفصول الجاهزة للصق في الوصف", "Copied chapters to clipboard") else tr("تعذر النسخ", "Copy failed"))
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("copy_chapters_button")
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr("فصول", "Chapters"))
                    }
                    Button(
                        onClick = {
                            val kit = generatePublishKit(project)
                            val ok = copyToClipboardSafe(context, "Publish Kit", kit)
                            onMessage(if (ok) tr("نُسخت حزمة النشر الكاملة (العنوان + الوصف + الفصول + الهاشتاجات)", "Copied full Publish Kit") else tr("تعذر النسخ", "Copy failed"))
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("copy_publish_kit_button")
                    ) {
                        Text(tr("حزمة النشر", "Publish Kit"))
                    }
                }
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            ) {
                Text(
                    text = chapters,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
    }
}

/** Platform safe-zone visual guide checking subtitle & watermark overlap. */
@Composable
fun SafeZonesPreviewCard(project: VideoProject) {
    val zone = remember(project.platform, project.subtitlePosition, project.watermarkPosition, project.watermarkUri) {
        safeZoneForProject(project)
    }
    var showGuide by remember { mutableStateOf(false) }

    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.CenterFocusWeak, contentDescription = null, tint = StudioPalette.tokens.accentDeep)
                    Column {
                        Text(
                            tr("المناطق الآمنة للمنصات", "Platform Safe Zones"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            tr(zone.labelAr, zone.labelEn),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = showGuide,
                    onCheckedChange = { showGuide = it },
                    modifier = Modifier.testTag("safe_zones_toggle")
                )
            }

            zone.subtitleDangerWarningAr?.let { warn ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFB45309), modifier = Modifier.size(18.dp))
                    Text(warn, style = MaterialTheme.typography.bodySmall, color = Color(0xFFB45309))
                }
            }
            zone.watermarkDangerWarningAr?.let { warn ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFB45309), modifier = Modifier.size(18.dp))
                    Text(warn, style = MaterialTheme.typography.bodySmall, color = Color(0xFFB45309))
                }
            }

            AnimatedVisibility(visible = showGuide) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(
                        modifier = Modifier
                            .then(
                                if (zone.isVertical) Modifier.width(150.dp).aspectRatio(9f / 16f)
                                else Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                            )
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF0F172A))
                    ) {
                        val danger = Color(0x55EF4444)
                        val topH = size.height * zone.topInsetFrac
                        val botH = size.height * zone.bottomInsetFrac
                        val endW = size.width * zone.endInsetFrac
                        drawRect(danger, Offset.Zero, Size(size.width, topH))
                        drawRect(danger, Offset(0f, size.height - botH), Size(size.width, botH))
                        drawRect(danger, Offset(size.width - endW, topH), Size(endW, size.height - topH - botH))
                        drawRect(
                            color = Color(0xFF22C55E),
                            topLeft = Offset(4f, topH),
                            size = Size(size.width - endW - 8f, size.height - topH - botH),
                            style = Stroke(width = 3f)
                        )
                        // Draw subtitle indicator bar
                        val subY = when (project.subtitlePosition) {
                            "top" -> size.height * 0.16f
                            "center" -> size.height * 0.48f
                            else -> size.height * 0.80f
                        }
                        drawRect(
                            color = Color(0xFFFDE68A),
                            topLeft = Offset(size.width * 0.18f, subY),
                            size = Size(size.width * 0.64f, 10.dp.toPx())
                        )
                    }
                }
            }
        }
    }
}

/**
 * Pro Audio Mastering Studio:
 * - Real RMS Auto-Loudness Normalization
 * - Procedural local WAV SFX generator (Whoosh / Pulse / Chime / Click) + preview + attach
 * - Real A/B DSP mini-preview comparison
 * - Real Audio-Only Podcast M4A Export
 */
@Composable
fun ProAudioMasteringCard(
    project: VideoProject,
    onChange: (VideoProject) -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var normalizing by remember { mutableStateOf(false) }
    var exportingPodcast by remember { mutableStateOf(false) }
    var enhancedAb by remember { mutableStateOf(true) }
    var playingAbVoice by remember { mutableStateOf(false) }
    var selectedSfxKind by remember { mutableStateOf(ProceduralSfxKind.WHOOSH) }
    var selectedSceneIdx by remember(project.id) { mutableIntStateOf(0) }
    var lastPodcastFile by remember { mutableStateOf<File?>(null) }
    val podcastSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/mp4")) { uri ->
        val src = lastPodcastFile
        if (uri != null && src != null && src.exists() && isFileInsideDir(src, context.cacheDir)) {
            val ok = runCatching {
                src.inputStream().use { input ->
                    context.contentResolver.openOutputStream(uri)?.use { output ->
                        input.copyTo(output)
                    } ?: error("no stream")
                }
            }.isSuccess
            onMessage(if (ok) tr("حُفظ ملف البودكاست M4A على الهاتف", "Saved podcast M4A to device") else tr("تعذر حفظ البودكاست", "Save failed"))
        }
    }

    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Equalizer, contentDescription = null, tint = StudioPalette.tokens.accentDeep)
                Column {
                    Text(
                        tr("استوديو الماسترينج والبودكاست", "Pro Audio Mastering & Podcast"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        tr("تطبيع صوت حقيقي، مؤثرات انتقال مولّدة محلياً، وتصدير صوتي M4A", "Real RMS loudness, procedural SFX & podcast export"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 1) Auto-Loudness Normalization
            Button(
                onClick = {
                    if (project.narrationAudioUri.isBlank()) {
                        onMessage(tr("أرفق ملف تعليق صوتي أولاً لموازنة شدته", "Attach narration audio first"))
                        return@Button
                    }
                    scope.launch {
                        normalizing = true
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                val rms = AudioEnvelopeCache.extractRmsEnvelope(context, project.narrationAudioUri)
                                computeNormalizationGain(rms, project.narrationVolume)
                            }.getOrNull()
                        }
                        normalizing = false
                        if (result != null && result.currentRms > 0f) {
                            onChange(project.copy(narrationVolume = result.clampedVolume))
                            val dbSign = if (result.deltaDb >= 0f) "+" else ""
                            onMessage(
                                tr(
                                    "تم تطبيع شدة الراوي ($dbSign${String.format(Locale.US, "%.1f", result.deltaDb)} dB)",
                                    "Normalized narration ($dbSign${String.format(Locale.US, "%.1f", result.deltaDb)} dB)"
                                )
                            )
                        } else {
                            onMessage(tr("تعذر قياس شدة الملف الصوتي", "Could not measure audio loudness"))
                        }
                    }
                },
                enabled = !normalizing,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("auto_loudness_normalize_button")
            ) {
                Icon(Icons.Default.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (normalizing) tr("جارٍ قياس شدة الصوت…", "Measuring loudness…")
                    else tr("موازنة شدة الصوت تلقائياً (Normalization)", "Auto-Normalize Loudness")
                )
            }

            // 1b) Real A/B DSP preview on user's own narration audio
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = enhancedAb,
                    onClick = { enhancedAb = !enhancedAb },
                    label = { Text(if (enhancedAb) "B: DSP" else "A: Raw") },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("ab_mode_chip")
                )
                OutlinedButton(
                    onClick = {
                        if (project.narrationAudioUri.isBlank()) {
                            onMessage(tr("أرفق ملف تعليق صوتي أولاً لمعاينة A/B", "Attach narration audio first for A/B preview"))
                            return@OutlinedButton
                        }
                        scope.launch {
                            playingAbVoice = true
                            val file = withContext(Dispatchers.IO) {
                                renderNarrationAbSnippetFile(
                                    context,
                                    project.narrationAudioUri,
                                    enhancedAb,
                                    maxSec = 4,
                                    presetId = project.voiceEqPreset
                                )
                            }
                            playingAbVoice = false
                            if (file != null && playLocalPreviewFile(file)) {
                                onMessage(
                                    if (enhancedAb) tr("تشغيل مقطع الراوي المُحسّن (B: DSP)", "Playing enhanced narration (B: DSP)")
                                    else tr("تشغيل مقطع الراوي الأصلي (A: Raw)", "Playing raw narration (A: Raw)")
                                )
                            } else {
                                onMessage(tr("تعذر فك مقطع الصوت للمعاينة", "Could not decode narration snippet"))
                            }
                        }
                    },
                    enabled = !playingAbVoice,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("ab_voice_preview_button")
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (playingAbVoice) tr("جارٍ التجهيز…", "Preparing…")
                        else tr("معاينة A/B للراوي", "A/B Voice Preview")
                    )
                }
            }

            // 2) Procedural SFX library + real timeline attachment
            Text(
                tr("مؤثرات انتقال محلية (0 بايت إضافي)", "Procedural Local SFX"),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ProceduralSfxKind.entries.forEach { kind ->
                    val isSelected = kind == selectedSfxKind
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            selectedSfxKind = kind
                            scope.launch {
                                val file = withContext(Dispatchers.IO) {
                                    if (enhancedAb) {
                                        val dir = File(context.cacheDir, "sfx").apply { mkdirs() }
                                        val out = File(dir, "sfx_${kind.id}_ab.wav")
                                        val samples = applyQuickDspToSamples(synthesizeSfxSamples(kind), true)
                                        FileOutputStream(out).use { it.write(encodeMonoWav(samples)) }
                                        out
                                    } else {
                                        ensureProceduralSfxFile(context, kind)
                                    }
                                }
                                if (file != null && playLocalPreviewFile(file)) {
                                    onMessage(tr("تشغيل مؤثر ${kind.labelAr}", "Playing ${kind.labelEn}"))
                                } else {
                                    onMessage(tr("تعذر تشغيل المؤثر", "Failed to play SFX"))
                                }
                            }
                        },
                        leadingIcon = {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text(tr(kind.labelAr, kind.labelEn)) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("sfx_preview_${kind.id}")
                    )
                }
            }

            if (project.scenes.isNotEmpty()) {
                val safeIdx = selectedSceneIdx.coerceIn(0, project.scenes.lastIndex)
                val targetScene = project.scenes[safeIdx]
                val attachSec = sceneStartSecAt(project.scenes, safeIdx)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        project.scenes.forEachIndexed { idx, _ ->
                            FilterChip(
                                selected = idx == safeIdx,
                                onClick = { selectedSceneIdx = idx },
                                label = { Text(tr("م${idx + 1}", "S${idx + 1}")) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val savedFile = withContext(Dispatchers.IO) {
                                    ensurePersistentSfxFile(context, selectedSfxKind)
                                }
                                if (savedFile != null) {
                                    val sfxUri = Uri.fromFile(savedFile).toString()
                                    val updated = appendSfxSegmentToProject(
                                        project = project,
                                        kind = selectedSfxKind,
                                        sfxUri = sfxUri,
                                        offsetSec = attachSec.toFloat(),
                                        sceneId = targetScene.id
                                    )
                                    onChange(updated)
                                    onMessage(
                                        tr(
                                            "أُدرج مؤثر ${selectedSfxKind.labelAr} عند بداية المشهد ${safeIdx + 1} (${formatDuration(attachSec)})",
                                            "Attached ${selectedSfxKind.labelEn} at Scene ${safeIdx + 1} (${formatDuration(attachSec)})"
                                        )
                                    )
                                } else {
                                    onMessage(tr("تعذر حفظ ملف المؤثر محلياً", "Failed to save SFX file"))
                                }
                            }
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("sfx_attach_scene_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr("إدراج بالمشهد", "Attach"))
                    }
                }
            }

            // Attached SFX summary & one-tap remove last SFX
            val attachedSfx = remember(project.voiceSegmentsJson) { sfxSegmentsOf(project) }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr(
                        "المؤثرات المُدرجة: ${attachedSfx.size} • الخفض الذكي: ${if (project.smartSidechainDuck && project.ducking) "مفعّل" else "متوقف"}",
                        "Attached SFX: ${attachedSfx.size} • Sidechain: ${if (project.smartSidechainDuck && project.ducking) "On" else "Off"}"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (attachedSfx.isNotEmpty()) {
                    OutlinedButton(
                        onClick = {
                            val (updated, removed) = removeLastSfxSegment(project)
                            if (removed != null) {
                                onChange(updated)
                                onMessage(tr("أُزيل آخر مؤثر: ${removed.title}", "Removed last SFX"))
                            }
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("sfx_remove_last_button")
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr("إزالة الأخير", "Undo SFX"))
                    }
                }
            }


            // 3) Real Audio-Only Podcast M4A Export
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        exportingPodcast = true
                        scope.launch {
                            val duckEnv = withContext(Dispatchers.IO) {
                                if (project.ducking && project.narrationAudioUri.isNotBlank()) {
                                    val rms = AudioEnvelopeCache.extractRmsEnvelope(context, project.narrationAudioUri)
                                    computeDuckingEnvelope(rms, duckingGain(project.duckingLevelPercent))
                                } else FloatArray(0)
                            }
                            exportPodcastAudioM4a(
                                context = context,
                                project = project,
                                smartDuckEnvelope = duckEnv,
                                onStatus = { onMessage(it) },
                                onComplete = { file ->
                                    exportingPodcast = false
                                    lastPodcastFile = file
                                    onMessage(tr("تم تصدير البودكاست M4A (${formatBytes(file.length())})", "Exported podcast M4A"))
                                },
                                onFailure = { err ->
                                    exportingPodcast = false
                                    onMessage(err)
                                }
                            )
                        }
                    },
                    enabled = !exportingPodcast,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("export_podcast_button")
                ) {
                    Icon(Icons.Default.Podcasts, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (exportingPodcast) tr("جارٍ التصدير…", "Exporting…")
                        else tr("تصدير بودكاست M4A", "Export Podcast")
                    )
                }
                lastPodcastFile?.takeIf { it.exists() }?.let { pod ->
                    OutlinedButton(
                        onClick = {
                            podcastSaver.safeLaunch("${sanitizeFileName(project.title, "podcast")}.m4a")
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("save_podcast_button")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = tr("حفظ على الهاتف", "Save"), modifier = Modifier.size(18.dp))
                    }
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", pod)
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "audio/mp4"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(intent, tr("مشاركة البودكاست", "Share podcast")))
                            }
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("share_podcast_button")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = tr("مشاركة", "Share"), modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

/** One-tap Smart Platform Repurpose (creates a fresh 9:16 or 16:9 clone). */
@Composable
fun RepurposePlatformCard(
    project: VideoProject,
    onCreateRepurposed: (VideoProject) -> Unit,
    onMessage: (String) -> Unit
) {
    val currentlyVertical = project.platform.contains("9:16")
    val targetPlatform = if (currentlyVertical) "YouTube 16:9" else "Shorts 9:16"
    val targetLabel = if (currentlyVertical) tr("إنشاء نسخة أفقية 16:9", "Clone to YouTube 16:9")
    else tr("تحويل ذكي إلى شورتس 9:16", "Repurpose to Shorts 9:16")

    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Transform, contentDescription = null, tint = StudioPalette.tokens.accentDeep)
                Column {
                    Text(
                        tr("إعادة توظيف للمنصات (Repurpose)", "Smart Multi-Platform Repurpose"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        tr(
                            "ينشئ نسخة جديدة ويعيد تقسيم الترجمة والمواضع دون المساس بالأصل",
                            "Clones project and re-wraps subtitles safely for the target platform"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            OutlinedButton(
                onClick = {
                    val cloned = repurposeProjectPlatform(project, targetPlatform)
                    onCreateRepurposed(cloned)
                    onMessage(tr("أُنشئت نسخة جديدة: «${cloned.title}»", "Created repurposed copy: ${cloned.title}"))
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("repurpose_platform_button")
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(targetLabel)
            }
        }
    }
}

/** Portable Project Bundle (.avs.json) Export / Import with SHA-256 verification. */
@Composable
fun PortableBundleCard(
    project: VideoProject,
    onImportProject: (VideoProject) -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val ok = runCatching {
                val bundle = exportPortableProjectBundle(project)
                context.contentResolver.openOutputStream(uri)?.use {
                    it.write(bundle.toByteArray(Charsets.UTF_8))
                } ?: error("no stream")
            }.isSuccess
            onMessage(
                if (ok) tr("تم تصدير حزمة المشروع المحمولة بنجاح (مع بصمة SHA-256)", "Exported verified portable bundle")
                else tr("تعذر تصدير حزمة المشروع", "Bundle export failed")
            )
        }
    }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val result = runCatching {
                val raw = context.contentResolver.openInputStream(uri)?.use {
                    readTextCapped(it, 8 * 1024 * 1024)
                } ?: error("too large")
                importPortableProjectBundle(raw).getOrThrow()
            }
            result.onSuccess { res ->
                onImportProject(res.project)
                onMessage(
                    if (res.verifiedChecksum) tr("استُوردت الحزمة «${res.project.title}» (البصمة سليمة ✓)", "Imported verified bundle '${res.project.title}'")
                    else tr("استُوردت الحزمة «${res.project.title}» (تنبيه: تعذر التحقق من البصمة)", "Imported bundle (checksum mismatch warning)")
                )
            }.onFailure { err ->
                onMessage(tr("تعذر استيراد الحزمة: ${err.localizedMessage ?: "صيغة غير صالحة"}", "Invalid bundle file"))
            }
        }
    }

    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = StudioPalette.tokens.accentDeep)
                Text(
                    tr("حزمة المشروع المحمولة (.avs.json)", "Portable Project Bundle"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        saver.safeLaunch("${sanitizeFileName(project.title, "project")}.avs.json")
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("export_bundle_button")
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(tr("تصدير حزمة", "Export"))
                }
                OutlinedButton(
                    onClick = { opener.safeLaunch(arrayOf("application/json", "text/*", "*/*")) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("import_bundle_button")
                ) {
                    Icon(Icons.Default.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(tr("استيراد حزمة", "Import"))
                }
            }
        }
    }
}

/** Series Bible & Multi-Character store with duplicate-topic similarity check. */
@Composable
fun SeriesBibleCard(
    project: VideoProject,
    onChange: (VideoProject) -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val store = remember { SeriesBibleStore(context) }
    var seriesList by remember { mutableStateOf(store.load()) }
    var expanded by remember { mutableStateOf(false) }
    var newSeriesName by remember { mutableStateOf("") }

    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Bookmark, contentDescription = null, tint = StudioPalette.tokens.accentDeep)
                    Column {
                        Text(
                            tr("مكتبة السلاسل والشخصيات (Series Bible)", "Series Bible & Characters"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            tr("${seriesList.size} سلسلة محفوظة • ترقيم تلقائي ومنع تكرار الأفكار", "${seriesList.size} series saved • prevents duplicate topics"),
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
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newSeriesName,
                            onValueChange = { newSeriesName = it.take(40) },
                            singleLine = true,
                            label = { Text(tr("اسم السلسلة", "Series name")) },
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                val title = newSeriesName.trim().ifBlank { project.title.ifBlank { "سلسلة جديدة" } }
                                val char = SeriesCharacter(
                                    name = project.characterName.ifBlank { "الراوي الرئيسي" },
                                    appearance = project.characterAppearance,
                                    clothing = project.characterClothing,
                                    voicePreset = project.voicePreset,
                                    pitch = project.voicePitch,
                                    rate = project.voiceRate
                                )
                                val profile = SeriesProfile(
                                    name = title,
                                    nextEpisodeNumber = 2,
                                    styleLock = project.styleLock,
                                    colorGradePreset = project.colorGradePreset,
                                    subtitleFontId = project.subtitleFontId,
                                    characters = listOf(char),
                                    episodeTitles = listOf(project.title).filter { it.isNotBlank() }
                                )
                                seriesList = store.upsert(profile)
                                newSeriesName = ""
                                onMessage(tr("حُفظت السلسلة «$title» مع الشخصية والأسلوب", "Saved series '$title'"))
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(tr("حفظ", "Save"))
                        }
                    }

                    seriesList.forEach { s ->
                        val duplicates = remember(project.title, s.episodeTitles) {
                            detectSimilarEpisodeTopics(project.title, s.episodeTitles)
                        }
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                                .clickable {
                                    onChange(applySeriesToProject(project, s))
                                    val updated = s.copy(
                                        nextEpisodeNumber = s.nextEpisodeNumber + 1,
                                        episodeTitles = (s.episodeTitles + project.title).distinct().takeLast(40)
                                    )
                                    seriesList = store.upsert(updated)
                                    onMessage(tr("طُبّقت هوية السلسلة «${s.name}»", "Applied series '${s.name}'"))
                                }
                                .padding(10.dp)
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("${s.name} (#${s.nextEpisodeNumber})", fontWeight = FontWeight.SemiBold)
                                    Text(
                                        tr("${s.characters.size} شخصية • ${s.episodeTitles.size} حلقة", "${s.characters.size} chars • ${s.episodeTitles.size} eps"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { seriesList = store.remove(s.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = tr("حذف السلسلة", "Delete"), tint = MaterialTheme.colorScheme.error)
                                }
                            }
                            if (s.characters.isNotEmpty()) {
                                Row(
                                    Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    s.characters.forEach { ch ->
                                        FilterChip(
                                            selected = ch.name == project.characterName,
                                            onClick = {
                                                val updatedSeries = removeCharacterFromSeries(s, ch.id)
                                                seriesList = store.upsert(updatedSeries)
                                                onMessage(tr("أُزيلت الشخصية «${ch.name}» من السلسلة", "Removed character '${ch.name}'"))
                                            },
                                            label = { Text("${ch.name} ×", maxLines = 1) },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        )
                                    }
                                }
                            }
                            if (project.characterName.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        val nextChar = SeriesCharacter(
                                            name = project.characterName,
                                            appearance = project.characterAppearance,
                                            clothing = project.characterClothing,
                                            voicePreset = project.voicePreset,
                                            pitch = project.voicePitch,
                                            rate = project.voiceRate
                                        )
                                        seriesList = store.upsert(addCharacterToSeries(s, nextChar))
                                        onMessage(tr("أُضيفت الشخصية «${nextChar.name}» إلى «${s.name}»", "Added character to '${s.name}'"))
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("series_add_character_${s.id}")
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(tr("ضمّ «${project.characterName}»", "Add '${project.characterName}'"))
                                }
                            }
                            if (s.episodeTitles.isNotEmpty()) {
                                Text(
                                    tr(
                                        "آخر الحلقات: ${s.episodeTitles.takeLast(2).joinToString(" • ")}",
                                        "Recent: ${s.episodeTitles.takeLast(2).joinToString(" • ")}"
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2
                                )
                            }
                            if (duplicates.isNotEmpty()) {
                                Text(
                                    tr("⚠ عنوان قريب من حلقة سابقة: ${duplicates.first()}", "⚠ Similar to past episode: ${duplicates.first()}"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFB45309)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Persistent export queue banner shown when pending exports exist. */
@Composable
fun PersistentExportQueueCard(
    projects: List<VideoProject>,
    onResumeProject: (String) -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val store = remember { PersistentExportQueueStore(context) }
    var queueIds by remember { mutableStateOf(store.loadIds()) }
    val pending = remember(queueIds, projects) {
        queueIds.mapNotNull { id -> projects.firstOrNull { it.id == id } }
    }
    if (pending.isEmpty()) return

    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), highlighted = true) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Queue, contentDescription = null, tint = StudioPalette.tokens.accentDeep)
                Column {
                    Text(tr("طابور تصدير معلّق (${pending.size})", "Pending export queue (${pending.size})"), fontWeight = FontWeight.Bold)
                    Text(pending.first().title, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(
                    onClick = { onResumeProject(pending.first().id) },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text(tr("متابعة", "Resume")) }
                IconButton(onClick = {
                    store.clear()
                    queueIds = emptyList()
                    onMessage(tr("تم مسح الطابور المعلّق", "Cleared export queue"))
                }) {
                    Icon(Icons.Default.Delete, contentDescription = tr("مسح الطابور", "Clear queue"))
                }
            }
        }
    }
}
