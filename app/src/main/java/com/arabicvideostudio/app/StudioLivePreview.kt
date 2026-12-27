package com.arabicvideostudio.app

import android.graphics.Bitmap
import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusWeak
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------------------
// StudioLivePreview — Real-time synced preview before heavy MP4 encoding:
//  - Displays actual scene images (decoded safely on Dispatchers.IO)
//  - Applies live ColorGradePreset ColorFilter preview
//  - Plays real attached narration audio synced to the playhead clock
//  - Renders real bundled Arabic font + Karaoke word-by-word highlight
//  - Optional Safe Zones overlay directly over the live frame
// ---------------------------------------------------------------------------

/** Returns the scene start timestamp in seconds for [sceneIndex]. */
fun sceneStartSecAt(scenes: List<Scene>, sceneIndex: Int): Int {
    if (sceneIndex <= 0 || scenes.isEmpty()) return 0
    return scenes.take(sceneIndex.coerceAtMost(scenes.size)).sumOf { it.duration.coerceAtLeast(1) }
}

/** Finds the active scene index for a given playback position in milliseconds. */
fun sceneIndexAtMs(scenes: List<Scene>, timeMs: Long): Int {
    if (scenes.isEmpty()) return 0
    val sec = (timeMs / 1000L).coerceAtLeast(0L)
    var acc = 0L
    scenes.forEachIndexed { idx, s ->
        acc += s.duration.coerceAtLeast(1)
        if (sec < acc) return idx
    }
    return scenes.lastIndex
}

/** Returns "intro", "outro", or null depending on enabled slates and playhead [positionMs]. */
fun liveSlatePhaseAtMs(
    project: VideoProject,
    positionMs: Long,
    totalMs: Long,
    slateDurationMs: Long = 2_000L
): String? {
    if (totalMs <= 0L) return null
    val window = slateDurationMs.coerceAtMost((totalMs / 3L).coerceAtLeast(1_000L))
    if (project.introSlateEnabled && positionMs in 0L until window) return "intro"
    if (project.outroSlateEnabled && positionMs >= (totalMs - window).coerceAtLeast(0L)) return "outro"
    return null
}

/** Row-major 4x5 Compose ColorMatrix approximating a [ColorGradePreset]. */
private fun composeColorMatrixFor(preset: ColorGradePreset): ColorMatrix {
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

@Composable
fun LiveSyncedPreviewCard(
    project: VideoProject,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val totalMs = remember(project.scenes) {
        (project.scenes.sumOf { it.duration.coerceAtLeast(1) } * 1000L).coerceAtLeast(1000L)
    }
    val cues = remember(project.subtitlesSrt) { parseSrt(project.subtitlesSrt).first }
    val zone = remember(project.platform, project.subtitlePosition, project.watermarkPosition, project.watermarkUri) {
        safeZoneForProject(project)
    }
    val gradePreset = remember(project.colorGradePreset) { colorGradeById(project.colorGradePreset) }
    val gradeFilter = remember(gradePreset) {
        if (gradePreset.id == "none") null else ColorFilter.colorMatrix(composeColorMatrixFor(gradePreset))
    }

    var playing by remember(project.id) { mutableStateOf(false) }
    var positionMs by remember(project.id) { mutableLongStateOf(0L) }
    var showSafeZone by remember { mutableStateOf(false) }
    var activeThumb by remember { mutableStateOf<Bitmap?>(null) }

    val activeSceneIdx = remember(project.scenes, positionMs) {
        sceneIndexAtMs(project.scenes, positionMs)
    }
    val activeScene = project.scenes.getOrNull(activeSceneIdx)

    // Decode scene thumbnail off main thread cleanly
    LaunchedEffect(activeScene?.id, activeScene?.imageUri) {
        val uriStr = activeScene?.imageUri.orEmpty()
        activeThumb = if (uriStr.isBlank()) null else {
            withContext(Dispatchers.IO) {
                runCatching { decodeDownsampled(context, uriStr, 640) }.getOrNull()
            }
        }
    }

    // Optional synced MediaPlayer for narration audio
    var audioPlayer by remember(project.id, project.narrationAudioUri) { mutableStateOf<MediaPlayer?>(null) }
    DisposableEffect(project.id, project.narrationAudioUri) {
        onDispose {
            runCatching { audioPlayer?.release() }
            audioPlayer = null
        }
    }

    fun startOrPauseAudio(shouldPlay: Boolean, seekMs: Long) {
        if (project.narrationAudioUri.isBlank()) return
        runCatching {
            val mp = audioPlayer ?: MediaPlayer().apply {
                setDataSource(context, Uri.parse(project.narrationAudioUri))
                prepare()
            }.also { audioPlayer = it }
            val narrMs = (seekMs - project.narrationOffsetSec * 1000L).coerceAtLeast(0L)
            if (shouldPlay && narrMs < mp.duration) {
                mp.seekTo(narrMs.toInt())
                mp.start()
            } else if (!shouldPlay && mp.isPlaying) {
                mp.pause()
            }
        }
    }

    // Smooth ~12fps playback clock while previewing
    LaunchedEffect(playing, totalMs) {
        if (!playing) {
            startOrPauseAudio(false, positionMs)
            return@LaunchedEffect
        }
        startOrPauseAudio(true, positionMs)
        while (playing) {
            delay(80L)
            val next = positionMs + 80L
            if (next >= totalMs) {
                positionMs = 0L
                playing = false
                startOrPauseAudio(false, 0L)
                break
            }
            positionMs = next
        }
    }

    GlassCard(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), highlighted = playing) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Movie, contentDescription = null, tint = StudioPalette.tokens.accentDeep)
                    Column {
                        Text(
                            tr("معاينة حيّة متزامنة", "Live Synced Preview"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            tr(
                                "تشمل الفلتر اللوني والخط والكاريوكي والصوت قبل التصدير",
                                "Includes color grade, font, karaoke & audio before export"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = { showSafeZone = !showSafeZone },
                    modifier = Modifier.testTag("live_preview_safezone_toggle")
                ) {
                    Icon(
                        Icons.Default.CenterFocusWeak,
                        contentDescription = tr("إظهار المناطق الآمنة", "Toggle safe zones"),
                        tint = if (showSafeZone) Color(0xFF22C55E) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Live frame canvas
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .then(
                            if (zone.isVertical) Modifier.width(196.dp).aspectRatio(9f / 16f)
                            else Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                        )
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF0F172A)),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = activeThumb
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = activeScene?.title ?: "معاينة المشهد",
                            contentScale = ContentScale.Crop,
                            colorFilter = gradeFilter,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Icon(Icons.Default.Movie, contentDescription = null, tint = Color(0x99FFFFFF), modifier = Modifier.size(32.dp))
                            Text(
                                activeScene?.title?.ifBlank { tr("مشهد ${activeSceneIdx + 1}", "Scene ${activeSceneIdx + 1}") }
                                    ?: tr("أضف مشاهد للمعاينة", "Add scenes to preview"),
                                color = Color(0xCCFFFFFF),
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    // Live synced watermark badge matching chosen corner & opacity
                    if (project.watermarkUri.isNotBlank() || project.watermarkText.isNotBlank()) {
                        val wmAlign = when (project.watermarkPosition) {
                            "top_start" -> Alignment.TopStart
                            "top_end" -> Alignment.TopEnd
                            "bottom_start" -> Alignment.BottomStart
                            "center" -> Alignment.Center
                            else -> Alignment.BottomEnd
                        }
                        Surface(
                            color = Color.Black.copy(alpha = (project.watermarkOpacity * 0.65f).coerceIn(0.2f, 0.8f)),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .align(wmAlign)
                                .padding(10.dp)
                        ) {
                            Text(
                                text = project.watermarkText.ifBlank { tr("شعار", "LOGO") },
                                color = Color.White.copy(alpha = project.watermarkOpacity.coerceIn(0.25f, 1f)),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // Live Lower-Third speaker banner preview (matches export timing)
                    if (isLowerThirdVisibleAtMs(project, positionMs)) {
                        Surface(
                            color = Color(0xE00F172A),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(horizontal = 16.dp, vertical = 38.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    Modifier
                                        .width(3.dp)
                                        .height(26.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(Color(0xFF38BDF8))
                                )
                                Column {
                                    Text(
                                        project.lowerThirdTitle,
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (project.lowerThirdSubtitle.isNotBlank()) {
                                        Text(
                                            project.lowerThirdSubtitle,
                                            color = Color(0xFFBAE6FD),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Live synced subtitle overlay (font + style mode + karaoke word highlight!)
                    val activeCue = remember(cues, positionMs) { cueAt(cues, positionMs) }
                    val slatePhase = remember(project.introSlateEnabled, project.outroSlateEnabled, positionMs, totalMs) {
                        liveSlatePhaseAtMs(project, positionMs, totalMs)
                    }
                    if (slatePhase != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xD80B1220)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(18.dp)
                            ) {
                                Text(
                                    text = if (slatePhase == "intro") tr("شاشة البداية", "INTRO SLATE")
                                    else tr("شاشة النهاية", "OUTRO SLATE"),
                                    color = Color(0xFFFDE68A),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = project.title.ifBlank { tr("استوديو الفيديو العربي", "Arabic Video Studio") },
                                    color = Color.White,
                                    fontFamily = StudioFontRegistry.fontFamilyFor(project.subtitleFontId),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    } else if (activeCue != null) {
                        val subAlign = when (project.subtitlePosition) {
                            "top" -> Alignment.TopCenter
                            "center" -> Alignment.Center
                            else -> Alignment.BottomCenter
                        }
                        val hi = activeWordRange(activeCue.text, activeCue.startMs, activeCue.endMs, positionMs)
                        val annotated = buildAnnotatedString {
                            val baseColor = when (project.subtitleColor) {
                                "yellow" -> Color.Yellow
                                "cyan" -> Color.Cyan
                                else -> Color.White
                            }
                            if (project.subtitleStyleMode == "karaoke" && hi != null) {
                                val s = hi.startChar.coerceIn(0, activeCue.text.length)
                                val e = hi.endChar.coerceIn(s, activeCue.text.length)
                                withStyle(SpanStyle(color = baseColor)) { append(activeCue.text.substring(0, s)) }
                                withStyle(SpanStyle(color = Color(0xFFFFD54F), fontWeight = FontWeight.ExtraBold)) {
                                    append(activeCue.text.substring(s, e))
                                }
                                withStyle(SpanStyle(color = baseColor)) { append(activeCue.text.substring(e)) }
                            } else {
                                withStyle(SpanStyle(color = baseColor)) { append(activeCue.text) }
                            }
                        }
                        val subBg = when (project.subtitleStyleMode) {
                            "cinema" -> Color(0xD8000000)
                            "karaoke" -> Color(0xA60F172A)
                            "outline" -> Color.Transparent
                            else -> if (project.subtitleBackground) Color(0xB8000000) else Color.Transparent
                        }
                        Surface(
                            color = subBg,
                            shape = RoundedCornerShape(if (project.subtitleStyleMode == "cinema") 4.dp else 10.dp),
                            modifier = Modifier
                                .align(subAlign)
                                .padding(horizontal = 12.dp, vertical = 14.dp)
                        ) {
                            Text(
                                text = annotated,
                                fontFamily = StudioFontRegistry.fontFamilyFor(project.subtitleFontId),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // Optional Safe Zones guide overlay
                    if (showSafeZone) {
                        Canvas(Modifier.fillMaxSize()) {
                            val topH = size.height * zone.topInsetFrac
                            val botH = size.height * zone.bottomInsetFrac
                            val endW = size.width * zone.endInsetFrac
                            drawRect(Color(0x44EF4444), Offset.Zero, Size(size.width, topH))
                            drawRect(Color(0x44EF4444), Offset(0f, size.height - botH), Size(size.width, botH))
                            drawRect(Color(0x44EF4444), Offset(size.width - endW, topH), Size(endW, size.height - topH - botH))
                            drawRect(
                                Color(0xFF22C55E),
                                Offset(2f, topH),
                                Size(size.width - endW - 4f, size.height - topH - botH),
                                style = Stroke(2.5f)
                            )
                        }
                    }
                }
            }

            // Playback controls & scrubber
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = { playing = !playing },
                    modifier = Modifier.testTag("live_preview_play_button")
                ) {
                    Icon(
                        if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (playing) tr("إيقاف مؤقت", "Pause") else tr("تشغيل", "Play"),
                        tint = StudioPalette.tokens.accentDeep
                    )
                }
                IconButton(
                    onClick = {
                        playing = false
                        positionMs = 0L
                        startOrPauseAudio(false, 0L)
                    },
                    modifier = Modifier.testTag("live_preview_restart_button")
                ) {
                    Icon(Icons.Default.Replay, contentDescription = tr("إعادة", "Restart"))
                }
                Slider(
                    value = (positionMs.toFloat() / totalMs).coerceIn(0f, 1f),
                    onValueChange = { frac ->
                        val next = (frac * totalMs).toLong()
                        positionMs = next
                        if (playing) startOrPauseAudio(true, next)
                    },
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "${formatDuration((positionMs / 1000L).toInt())}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Timeline marker pins bar (matches export chapters & timeline pins)
            val previewMarkers = remember(project.timelineMarkersJson) {
                parseTimelineMarkers(project.timelineMarkersJson)
            }
            if (previewMarkers.isNotEmpty()) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .padding(horizontal = 8.dp)
                ) {
                    val totalS = (totalMs / 1000f).coerceAtLeast(1f)
                    previewMarkers.forEach { m ->
                        val mx = (m.timeSec / totalS).coerceIn(0f, 1f) * size.width
                        drawCircle(
                            color = Color(0xFFF59E0B),
                            radius = 4.5f,
                            center = Offset(mx, size.height / 2f)
                        )
                    }
                }
            }

            // Quick scene jump strip
            if (project.scenes.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    project.scenes.forEachIndexed { idx, scene ->
                        val startMs = sceneStartSecAt(project.scenes, idx) * 1000L
                        FilterChip(
                            selected = idx == activeSceneIdx,
                            onClick = {
                                positionMs = startMs
                                if (playing) startOrPauseAudio(true, startMs)
                            },
                            label = {
                                Text(
                                    tr("م${idx + 1}", "S${idx + 1}") +
                                        scene.title.take(10).let { if (it.isNotBlank()) " · $it" else "" },
                                    maxLines = 1
                                )
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("live_preview_jump_scene_${idx}")
                        )
                    }
                }
            }
        }
    }
}
