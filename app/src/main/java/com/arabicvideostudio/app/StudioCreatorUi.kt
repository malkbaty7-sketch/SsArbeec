package com.arabicvideostudio.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Queue
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import kotlin.math.max
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------
// StudioCreatorUi — Liquid Glass creator cards for the 7 upgraded services:
//  1) ThumbnailMakerCard (1280×720 / 720×1280 PNG save & share)
//  2) BeatSyncCard (offline RMS onset beat detection & auto-cuts)
//  3) VoicePolishEqCard (HPF + presence + noise gate + A/B listening preview)
//  4) TimelineMarkersCard (pins + chapters + auto-SFX at markers)
//  5) TextWatermarkAndLowerThirdCard (live pill preview + export burn-in)
//  6) BatchExportManagerCard (multi-project persistent batch export queue)
// ---------------------------------------------------------------------------

/** 1) High-res RTL Thumbnail Maker Studio card. */
@Composable
fun ThumbnailMakerCard(
    project: VideoProject,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isVertical = project.platform.contains("9:16")
    val imageScenes = remember(project.scenes) { project.scenes.filter { it.imageUri.isNotBlank() } }
    var selectedSceneIdx by remember(project.id) { mutableIntStateOf(0) }
    var headline by remember(project.id) { mutableStateOf(project.title.ifBlank { "استوديو الفيديو العربي" }) }
    var badge by remember(project.id) { mutableStateOf("الحلقة 1") }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var rendering by remember { mutableStateOf(false) }
    var pendingSaveFile by remember { mutableStateOf<File?>(null) }

    val saveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/png")
    ) { destUri: Uri? ->
        val src = pendingSaveFile
        pendingSaveFile = null
        if (destUri == null || src == null || !src.exists()) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(destUri)?.use { out ->
                        FileInputStream(src).use { it.copyTo(out) }
                    } != null
                }.getOrDefault(false)
            }
            onMessage(
                if (ok) tr("تم حفظ الصورة المصغّرة بنجاح", "Thumbnail saved successfully")
                else tr("تعذر حفظ الصورة المصغّرة", "Failed to save thumbnail")
            )
        }
    }

    val chosenUri = imageScenes.getOrNull(selectedSceneIdx.coerceIn(0, max(0, imageScenes.lastIndex)))?.imageUri.orEmpty()
    val gradePreset = remember(project.colorGradePreset) { colorGradeById(project.colorGradePreset) }

    LaunchedEffect(project.id, chosenUri, headline, badge, gradePreset.id, isVertical, project.subtitleFontId) {
        rendering = true
        val bmp = withContext(Dispatchers.IO) {
            runCatching {
                val src = if (chosenUri.isNotBlank()) decodeDownsampled(context, chosenUri, 1280) else null
                val tf = StudioFontRegistry.typefaceFor(context, project.subtitleFontId)
                renderThumbnailBitmap(
                    sourceBitmap = src,
                    title = headline,
                    badgeText = badge,
                    preset = gradePreset,
                    isVertical = isVertical,
                    typeface = tf
                )
            }.getOrNull()
        }
        previewBitmap = bmp
        rendering = false
    }

    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Image, contentDescription = null, tint = StudioPalette.tokens.accentDeep)
                Column {
                    Text(
                        tr("استوديو الصورة المصغّرة", "Thumbnail Maker Studio"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    val (tw, th) = thumbnailDimensions(isVertical)
                    Text(
                        tr("تصميم غلاف $tw×$th مع الفلتر اللوني والخط العربي", "$tw×$th cover with color grade & Arabic title"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (imageScenes.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    imageScenes.forEachIndexed { idx, scene ->
                        FilterChip(
                            selected = idx == selectedSceneIdx,
                            onClick = { selectedSceneIdx = idx },
                            label = { Text(scene.title.ifBlank { tr("صورة ${idx + 1}", "Image ${idx + 1}") }.take(14)) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("thumbnail_scene_chip_$idx")
                        )
                    }
                }
            }

            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .then(
                            if (isVertical) Modifier.width(156.dp).aspectRatio(9f / 16f)
                            else Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                        )
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF0F172A)),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = previewBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = tr("معاينة الصورة المصغّرة", "Thumbnail preview"),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else if (rendering) {
                        Text(tr("جارٍ التجهيز…", "Rendering…"), color = Color.White, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            OutlinedTextField(
                value = headline,
                onValueChange = { headline = it.take(90) },
                label = { Text(tr("عنوان الغلاف البارز", "Cover headline")) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("thumbnail_headline_input")
            )
            OutlinedTextField(
                value = badge,
                onValueChange = { badge = it.take(24) },
                label = { Text(tr("شارة الزاوية (مثال: الحلقة 1)", "Badge pill (e.g. EP 1)")) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("thumbnail_badge_input")
            )

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val bmp = previewBitmap ?: return@Button
                        scope.launch {
                            val file = withContext(Dispatchers.IO) {
                                saveThumbnailFile(context, bmp, project.title)
                            }
                            if (file != null) {
                                pendingSaveFile = file
                                saveLauncher.launch("${sanitizeFileName(project.title, "thumbnail")}_thumb.png")
                            } else {
                                onMessage(tr("تعذر توليد ملف الصورة", "Could not create PNG file"))
                            }
                        }
                    },
                    enabled = previewBitmap != null,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("thumbnail_save_button")
                ) {
                    Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr("حفظ PNG", "Save PNG"))
                }
                OutlinedButton(
                    onClick = {
                        val bmp = previewBitmap ?: return@OutlinedButton
                        scope.launch {
                            val file = withContext(Dispatchers.IO) {
                                saveThumbnailFile(context, bmp, project.title)
                            }
                            if (file == null) {
                                onMessage(tr("تعذر تجهيز الصورة للمشاركة", "Could not prepare image for sharing"))
                                return@launch
                            }
                            runCatching {
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "image/png"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(intent, tr("مشاركة الصورة المصغّرة", "Share thumbnail")))
                            }.onFailure {
                                onMessage(tr("لا يوجد تطبيق مشاركة متاح", "No share target available"))
                            }
                        }
                    },
                    enabled = previewBitmap != null,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("thumbnail_share_button")
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr("مشاركة", "Share"))
                }
            }
        }
    }
}

/** 2) Offline RMS Beat-Sync Auto-Cuts card. */
@Composable
fun BeatSyncCard(
    project: VideoProject,
    onChange: (VideoProject) -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val totalSec = remember(project.scenes) { project.scenes.sumOf { it.duration.coerceAtLeast(1) }.toFloat().coerceAtLeast(4f) }
    var analysis by remember(project.musicAudioUri) { mutableStateOf<BeatAnalysisResult?>(null) }
    var analyzing by remember { mutableStateOf(false) }

    val accent = StudioPalette.tokens.accentDeep
    val pinColor = Color(0xFFF59E0B)

    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = accent)
                Column(Modifier.weight(1f)) {
                    Text(
                        tr("مزامنة المشاهد مع إيقاع الموسيقى", "Offline Beat-Sync Auto-Cuts"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        when {
                            project.musicAudioUri.isBlank() -> tr("أرفق موسيقى خلفية لاكتشاف الإيقاعات محلياً", "Attach background music to detect beats offline")
                            analyzing -> tr("جارٍ تحليل طاقة الإيقاع…", "Analyzing beat energy…")
                            analysis != null -> tr(
                                "اكتُشفت ${analysis?.beatTimesSec?.size ?: 0} نبضة • الإيقاع ≈ ${analysis?.estimatedBpm ?: 0} BPM",
                                "${analysis?.beatTimesSec?.size ?: 0} beats • ≈ ${analysis?.estimatedBpm ?: 0} BPM"
                            )
                            else -> tr("تحليل محلي للطاقة بدون إنترنت", "100% offline onset peak analysis")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            analysis?.let { res ->
                if (res.envelopePeaks.isNotEmpty()) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                    ) {
                        val step = size.width / max(1, res.envelopePeaks.size)
                        val barW = max(2f, step * 0.58f)
                        res.envelopePeaks.forEachIndexed { idx, p ->
                            val bh = max(4f, size.height * p.coerceIn(0.08f, 1f))
                            drawRoundRect(
                                color = accent.copy(alpha = 0.55f),
                                topLeft = Offset(idx * step, size.height - bh),
                                size = Size(barW, bh),
                                cornerRadius = CornerRadius(2f, 2f)
                            )
                        }
                        res.beatTimesSec.forEach { tSec ->
                            val bx = (tSec / totalSec).coerceIn(0f, 1f) * size.width
                            drawLine(
                                color = pinColor,
                                start = Offset(bx, 0f),
                                end = Offset(bx, size.height),
                                strokeWidth = 3f
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        if (project.musicAudioUri.isBlank()) {
                            onMessage(tr("أرفق ملف موسيقى خلفية أولاً", "Attach background music first"))
                            return@Button
                        }
                        scope.launch {
                            analyzing = true
                            val res = withContext(Dispatchers.IO) {
                                analyzeMusicBeats(context, project.musicAudioUri, totalSec)
                            }
                            analyzing = false
                            analysis = res
                            onMessage(
                                if (res.beatTimesSec.isNotEmpty()) tr(
                                    "اكتُشفت ${res.beatTimesSec.size} نبضة إيقاعية بنجاح",
                                    "Detected ${res.beatTimesSec.size} rhythmic beats"
                                ) else tr(
                                    "لم تُكتشف نبضات واضحة في الملف الصوتي",
                                    "No clear beat peaks detected"
                                )
                            )
                        }
                    },
                    enabled = !analyzing && project.musicAudioUri.isNotBlank(),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("beat_analyze_button")
                ) {
                    Icon(Icons.Default.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr("تحليل الإيقاع", "Analyze Beats"))
                }
                val detected = analysis?.beatTimesSec.orEmpty()
                if (detected.isNotEmpty() && project.scenes.size >= 2) {
                    OutlinedButton(
                        onClick = {
                            val synced = applyBeatSyncToScenes(project.scenes, detected)
                            onChange(project.copy(scenes = synced))
                            onMessage(tr("تمت مزامنة مدد المشاهد مع نبضات الموسيقى", "Synced scene durations to music beats"))
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("beat_sync_scenes_button")
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("مزامنة المشاهد", "Sync Cuts"))
                    }
                    OutlinedButton(
                        onClick = {
                            onChange(mergeBeatsAsMarkers(project, detected))
                            onMessage(tr("أُضيفت الإيقاعات كعلامات على التايملاين", "Added beats as timeline markers"))
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("beat_to_markers_button")
                    ) {
                        Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("إضافتها كعلامات", "Pin as Markers"))
                    }
                }
            }
        }
    }
}

/** 3) Offline Voice Polish / Denoise EQ preset selector with real A/B preview. */
@Composable
fun VoicePolishEqCard(
    project: VideoProject,
    onChange: (VideoProject) -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val activePreset = remember(project.voiceEqPreset) { voiceEqPresetById(project.voiceEqPreset) }
    var playing by remember { mutableStateOf(false) }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        highlighted = activePreset.id != "none"
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.VolumeUp, contentDescription = null, tint = StudioPalette.tokens.accentDeep)
                Column {
                    Text(
                        tr("تحسين الصوت وعزل الضوضاء (EQ + Gate)", "Voice Polish & Denoise DSP"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        tr(activePreset.descAr, activePreset.labelEn),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                voiceEqPresets.forEach { preset ->
                    FilterChip(
                        selected = preset.id == activePreset.id,
                        onClick = {
                            onChange(project.copy(voiceEqPreset = preset.id))
                            onMessage(tr("فُعّل نمط الصوت: ${preset.labelAr}", "Voice preset: ${preset.labelEn}"))
                        },
                        label = { Text(tr(preset.labelAr, preset.labelEn)) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("voice_eq_chip_${preset.id}")
                    )
                }
            }

            OutlinedButton(
                onClick = {
                    if (project.narrationAudioUri.isBlank()) {
                        onMessage(tr("أرفق تعليقاً صوتياً للاستماع للمعالجة", "Attach narration to preview DSP"))
                        return@OutlinedButton
                    }
                    scope.launch {
                        playing = true
                        val file = withContext(Dispatchers.IO) {
                            renderNarrationAbSnippetFile(
                                context = context,
                                uriString = project.narrationAudioUri,
                                enhanced = activePreset.id != "none",
                                maxSec = 4,
                                presetId = activePreset.id
                            )
                        }
                        playing = false
                        if (file != null && playLocalPreviewFile(file)) {
                            onMessage(tr("تشغيل المعاينة بنمط ${activePreset.labelAr}", "Playing ${activePreset.labelEn} preview"))
                        } else {
                            onMessage(tr("تعذر فك مقطع الصوت للمعاينة", "Could not decode narration snippet"))
                        }
                    }
                },
                enabled = !playing,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("voice_eq_preview_button")
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (playing) tr("جارٍ المعالجة…", "Processing…")
                    else tr("معاينة النمط المختار على صوت الراوي", "Preview Active Voice EQ")
                )
            }
        }
    }
}

/** 4) Persistent Timeline Markers manager (add, delete, copy as chapters, auto-SFX). */
@Composable
fun TimelineMarkersCard(
    project: VideoProject,
    onChange: (VideoProject) -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val markers = remember(project.timelineMarkersJson) { parseTimelineMarkers(project.timelineMarkersJson) }
    var secInput by remember(project.id) { mutableStateOf("0") }
    var labelInput by remember(project.id) { mutableStateOf("") }

    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.BookmarkAdd, contentDescription = null, tint = Color(0xFFF59E0B))
                Column {
                    Text(
                        tr("علامات التايملاين والفصول (${markers.size})", "Timeline Markers (${markers.size})"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        tr("تُعرض على المعاينة والتايملاين وتُدمج تلقائياً في فصول يوتيوب", "Shown on preview & timeline and merged into YouTube chapters"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = secInput,
                    onValueChange = { raw -> secInput = raw.filter { it.isDigit() }.take(4) },
                    label = { Text(tr("الثانية", "Sec")) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier
                        .width(86.dp)
                        .testTag("marker_second_input")
                )
                OutlinedTextField(
                    value = labelInput,
                    onValueChange = { labelInput = it.take(40) },
                    label = { Text(tr("عنوان العلامة", "Marker label")) },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("marker_label_input")
                )
                IconButton(
                    onClick = {
                        val s = secInput.toIntOrNull() ?: 0
                        val next = addTimelineMarker(project, s, labelInput)
                        onChange(next)
                        labelInput = ""
                        onMessage(tr("أُضيفت علامة عند ${formatChapterTimestamp(s)}", "Added marker at ${formatChapterTimestamp(s)}"))
                    },
                    modifier = Modifier.testTag("marker_add_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = tr("إضافة علامة", "Add marker"), tint = StudioPalette.tokens.accentDeep)
                }
            }

            if (markers.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    markers.take(10).forEach { m ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "${formatChapterTimestamp(m.timeSec)}  •  ${m.label}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        onChange(removeTimelineMarker(project, m.id))
                                        onMessage(tr("حُذفت العلامة", "Removed marker"))
                                    },
                                    modifier = Modifier.testTag("marker_delete_${m.timeSec}")
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = tr("حذف العلامة", "Delete marker"), modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val chapters = generateYouTubeChapters(project)
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("chapters", chapters))
                            onMessage(tr("نُسخت الفصول مع العلامات للحافظة", "Copied merged YouTube chapters"))
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("markers_copy_chapters_button")
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("نسخ كفصول يوتيوب", "Copy Chapters"))
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val file = withContext(Dispatchers.IO) {
                                    ensurePersistentSfxFile(context, ProceduralSfxKind.WHOOSH)
                                }
                                if (file == null) {
                                    onMessage(tr("تعذر توليد المؤثر الصوتي", "Could not generate SFX"))
                                    return@launch
                                }
                                val uriStr = Uri.fromFile(file).toString()
                                var updated = project
                                generateSfxOffsetsFromMarkers(markers).forEach { sec ->
                                    updated = appendSfxSegmentToProject(updated, ProceduralSfxKind.WHOOSH, uriStr, sec)
                                }
                                onChange(updated)
                                onMessage(tr("تم توزيع مؤثر Whoosh عند العلامات", "Placed Whoosh SFX at markers"))
                            }
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("markers_attach_sfx_button")
                    ) {
                        Icon(Icons.Default.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("مؤثر Whoosh عند العلامات", "Place SFX at Markers"))
                    }
                }
            }
        }
    }
}

/** 5) Text Watermark (`@handle`) & Broadcast Lower-Third Banner card. */
@Composable
fun TextWatermarkAndLowerThirdCard(
    project: VideoProject,
    onChange: (VideoProject) -> Unit,
    onMessage: (String) -> Unit
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        highlighted = project.watermarkText.isNotBlank() || project.lowerThirdEnabled
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Badge, contentDescription = null, tint = StudioPalette.tokens.accentDeep)
                Column {
                    Text(
                        tr("العلامة النصية وشريط التعريف السفلي", "Text Watermark & Lower-Third"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        tr("تُحرق مباشرةً في الفيديو المصدَّر وتظهر في المعاينة الحيّة", "Burned into MP4 export and shown in live preview"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            OutlinedTextField(
                value = project.watermarkText,
                onValueChange = { onChange(project.copy(watermarkText = it.take(40))) },
                label = { Text(tr("علامة نصية / معرّف القناة (مثال: @StudioAr)", "Text watermark (e.g. @StudioAr)")) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("watermark_text_input")
            )

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(tr("شريط تعريف المتحدث / العنوان (Lower-Third)", "Lower-Third speaker banner"), fontWeight = FontWeight.SemiBold)
                    Text(
                        tr("يظهر بنعومة في بداية الفيديو لمدة 5 ثوانٍ", "Fades in near start of video for ~5s"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = project.lowerThirdEnabled,
                    onCheckedChange = { enabled ->
                        onChange(project.copy(lowerThirdEnabled = enabled))
                        onMessage(
                            if (enabled) tr("فُعّل شريط التعريف السفلي", "Lower-Third enabled")
                            else tr("أُوقف شريط التعريف السفلي", "Lower-Third disabled")
                        )
                    },
                    modifier = Modifier.testTag("lower_third_switch")
                )
            }

            if (project.lowerThirdEnabled) {
                OutlinedTextField(
                    value = project.lowerThirdTitle,
                    onValueChange = { onChange(project.copy(lowerThirdTitle = it.take(64))) },
                    label = { Text(tr("الاسم أو العنوان الرئيسي", "Speaker name / title")) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("lower_third_title_input")
                )
                OutlinedTextField(
                    value = project.lowerThirdSubtitle,
                    onValueChange = { onChange(project.copy(lowerThirdSubtitle = it.take(80))) },
                    label = { Text(tr("الصفة أو الوصف المختصر", "Subtitle / role")) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("lower_third_subtitle_input")
                )
                if (project.lowerThirdTitle.isNotBlank()) {
                    Surface(
                        color = Color(0xE00F172A),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                Modifier
                                    .width(4.dp)
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color(0xFF38BDF8))
                            )
                            Column {
                                Text(project.lowerThirdTitle, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                if (project.lowerThirdSubtitle.isNotBlank()) {
                                    Text(project.lowerThirdSubtitle, color = Color(0xFFBAE6FD), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 6) True Multi-Project Batch Export Queue manager. */
@Composable
fun BatchExportManagerCard(
    projects: List<VideoProject>,
    onStartBatchExport: (List<String>) -> Unit,
    onResumeProject: (String) -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val store = remember { PersistentExportQueueStore(context) }
    var queueIds by remember { mutableStateOf(store.loadIds()) }
    var selectedIds by remember(projects) { mutableStateOf<Set<String>>(emptySet()) }
    var expandedPicker by remember { mutableStateOf(false) }

    val pending = remember(queueIds, projects) {
        queueIds.mapNotNull { id -> projects.firstOrNull { it.id == id } }
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        highlighted = pending.isNotEmpty()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Queue, contentDescription = null, tint = StudioPalette.tokens.accentDeep)
                    Column {
                        Text(
                            tr("طابور التصدير الدفعي (${pending.size})", "Batch Export Queue (${pending.size})"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            if (pending.isEmpty()) tr("اختر عدة مشاريع لتصديرها بالتتابع", "Pick multiple projects to export sequentially")
                            else pending.first().title,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                OutlinedButton(
                    onClick = { expandedPicker = !expandedPicker },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("batch_queue_toggle_picker")
                ) {
                    Text(if (expandedPicker) tr("إخفاء", "Hide") else tr("اختيار", "Pick"))
                }
            }

            if (pending.isNotEmpty()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onStartBatchExport(pending.map { it.id }) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("batch_queue_start_button")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr("تصدير الكل بالتتابع", "Export All"))
                    }
                    OutlinedButton(
                        onClick = { onResumeProject(pending.first().id) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("batch_queue_resume_button")
                    ) { Text(tr("متابعة", "Open")) }
                    IconButton(
                        onClick = {
                            store.clear()
                            queueIds = emptyList()
                            onMessage(tr("تم مسح طابور التصدير", "Cleared batch queue"))
                        },
                        modifier = Modifier.testTag("batch_queue_clear_button")
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = tr("مسح الطابور", "Clear queue"))
                    }
                }
            }

            if (expandedPicker && projects.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    projects.take(15).forEach { p ->
                        val checked = p.id in selectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    selectedIds = if (checked) selectedIds - p.id else selectedIds + p.id
                                }
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { on ->
                                    selectedIds = if (on) selectedIds + p.id else selectedIds - p.id
                                }
                            )
                            Text(
                                "${p.title.ifBlank { tr("مشروع بلا عنوان", "Untitled") }} (${p.scenes.size})",
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Button(
                        onClick = {
                            if (selectedIds.isEmpty()) {
                                onMessage(tr("حدد مشروعاً واحداً على الأقل", "Select at least one project"))
                                return@Button
                            }
                            val merged = (queueIds + selectedIds).distinct().take(50)
                            store.saveIds(merged)
                            queueIds = merged
                            selectedIds = emptySet()
                            expandedPicker = false
                            onMessage(tr("أُضيفت المشاريع لطابور التصدير (${merged.size})", "Queued ${merged.size} projects"))
                        },
                        enabled = selectedIds.isNotEmpty(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("batch_queue_add_selected_button")
                    ) {
                        Text(tr("إضافة المحدد (${selectedIds.size}) للطابور", "Add Selected (${selectedIds.size})"))
                    }
                }
            }
        }
    }
}
