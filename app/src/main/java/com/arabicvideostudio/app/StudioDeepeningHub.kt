package com.arabicvideostudio.app

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

// ---------------------------------------------------------------------------
// StudioDeepeningHub — Unified cross-module coherence engine connecting
// Scenes, Audio/SFX, Subtitles/Fonts, Safe Zones, Color Grade & Export into
// one honest readiness score, safe one-tap Auto-Polish, and SFX management.
// Strictly 100% offline, pure helpers unit-tested in StudioDeepeningTest.
// ---------------------------------------------------------------------------

data class StudioPillarScore(
    val id: String,
    val labelAr: String,
    val labelEn: String,
    val score: Int, // 0..100
    val detailAr: String,
    val detailEn: String,
    val section: EditorSection
)

data class StudioReadinessReport(
    val overallScore: Int, // 0..100
    val pillars: List<StudioPillarScore>,
    val autoFixCount: Int,
    val needsColorGradeSuggestion: Boolean
)

data class AutoPolishResult(
    val project: VideoProject,
    val fixesAppliedAr: List<String>,
    val fixesAppliedEn: List<String>
) {
    val changed: Boolean get() = fixesAppliedAr.isNotEmpty()
}

/** Returns only procedural SFX segments stored inside [project.voiceSegmentsJson]. */
fun sfxSegmentsOf(project: VideoProject): List<VoiceSegment> =
    parseVoiceSegments(project.voiceSegmentsJson).filter { it.presetId.startsWith("sfx_") }

/** Removes the most recently added procedural SFX segment while preserving all voice takes. */
fun removeLastSfxSegment(project: VideoProject): Pair<VideoProject, VoiceSegment?> {
    val all = parseVoiceSegments(project.voiceSegmentsJson)
    val lastIdx = all.indexOfLast { it.presetId.startsWith("sfx_") }
    if (lastIdx < 0) return project to null
    val removed = all[lastIdx]
    val next = all.toMutableList().apply { removeAt(lastIdx) }
    return project.copy(voiceSegmentsJson = serializeVoiceSegments(next)) to removed
}

/**
 * Builds valid, evenly timed SRT subtitles from [project.narration] or scene voice texts,
 * automatically wrapping long Arabic lines so generated cues pass [auditSubtitles].
 */
fun generateSrtFromProject(project: VideoProject): String {
    val sceneLines = project.scenes.mapIndexedNotNull { idx, scene ->
        val raw = scene.voiceText.trim()
        if (raw.isBlank()) null else idx to raw
    }
    val totalMs = (project.scenes.sumOf { it.duration.coerceAtLeast(1) } * 1000L).coerceAtLeast(4_000L)
    val cues = mutableListOf<SubtitleCue>()

    if (sceneLines.isNotEmpty()) {
        var cursorMs = 0L
        project.scenes.forEach { scene ->
            val durMs = scene.duration.coerceAtLeast(1) * 1000L
            val text = scene.voiceText.trim()
            if (text.isNotBlank()) {
                val maxLine = if (project.platform.contains("9:16")) 28 else 42
                val wrapped = wrapSubtitleLines(text, maxLine)
                val endMs = (cursorMs + durMs - 100L).coerceAtLeast(cursorMs + 800L)
                cues += SubtitleCue(cursorMs, endMs, wrapped)
            }
            cursorMs += durMs
        }
    } else if (project.narration.isNotBlank()) {
        val sentences = project.narration
            .split(Regex("[.!?؟\\n]+"))
            .map { it.trim() }
            .filter { it.isNotBlank() }
        if (sentences.isEmpty()) return ""
        val maxLine = if (project.platform.contains("9:16")) 28 else 42
        val sliceMs = (totalMs / sentences.size).coerceAtLeast(1_500L)
        sentences.forEachIndexed { idx, s ->
            val start = idx * sliceMs
            val end = (start + sliceMs - 100L).coerceAtLeast(start + 900L)
            cues += SubtitleCue(start, end, wrapSubtitleLines(s, maxLine))
        }
    }
    return if (cues.isEmpty()) "" else formatSrt(cues)
}

/** Computes a truthful 0..100 readiness breakdown across all 4 production pillars. */
fun computeStudioReadiness(project: VideoProject): StudioReadinessReport {
    val scenes = project.scenes
    val mediaReadyCount = scenes.count { it.imageUri.isNotBlank() || it.videoUri.isNotBlank() }
    val sceneScore = if (scenes.isEmpty()) 0 else {
        val mediaPct = (mediaReadyCount * 70) / scenes.size
        val titlePct = if (scenes.all { it.title.isNotBlank() }) 15 else 8
        val lockPct = if (project.styleLock.isNotBlank()) 15 else 0
        (mediaPct + titlePct + lockPct).coerceIn(0, 100)
    }

    val segments = parseVoiceSegments(project.voiceSegmentsJson)
    val sfxCount = segments.count { it.presetId.startsWith("sfx_") }
    val hasVoice = project.narrationAudioUri.isNotBlank() || segments.any { !it.presetId.startsWith("sfx_") }
    val hasMusic = project.musicAudioUri.isNotBlank()
    val duckNeeded = hasVoice && hasMusic
    val duckOk = !duckNeeded || (project.ducking && project.smartSidechainDuck)
    val hasVoiceEq = project.voiceEqPreset.isNotBlank() && project.voiceEqPreset != "none"
    val markerCount = parseTimelineMarkers(project.timelineMarkersJson).size
    val hasBrandOverlay = project.watermarkText.isNotBlank() ||
        (project.lowerThirdEnabled && project.lowerThirdTitle.isNotBlank())
    val audioScore = when {
        !hasVoice && !hasMusic && sfxCount == 0 -> 20
        hasVoice && hasMusic -> {
            (50 + (if (duckOk) 28 else 0) + (if (sfxCount > 0) 12 else 0) + (if (hasVoiceEq) 10 else 0)).coerceIn(0, 100)
        }
        hasVoice -> (70 + (if (sfxCount > 0) 15 else 8) + (if (hasVoiceEq) 15 else 0)).coerceIn(0, 100)
        else -> (55 + (if (sfxCount > 0) 15 else 0) + (if (markerCount > 0) 10 else 0)).coerceIn(0, 100)
    }

    val srtAudit = if (project.subtitlesSrt.isNotBlank()) auditSubtitles(project.subtitlesSrt) else null
    val hasSrtIssues = srtAudit != null && srtAudit.issues.isNotEmpty()
    val fontReady = project.subtitleFontId.isNotBlank()
    val subScore = when {
        project.subtitlesSrt.isNotBlank() -> {
            val base = 90 - (srtAudit?.issues?.size ?: 0).coerceAtMost(4) * 15
            (base + (if (fontReady) 10 else 0)).coerceIn(15, 100)
        }
        project.narration.isBlank() -> 65
        else -> 35
    }

    val zone = safeZoneForProject(project)
    val hasSafeSubIssue = zone.subtitleDangerWarningAr != null
    val hasSafeWmIssue = zone.watermarkDangerWarningAr != null
    val hasGrade = project.colorGradePreset.isNotBlank() && project.colorGradePreset != "none"
    val hasSlates = project.introSlateEnabled || project.outroSlateEnabled
    val exportScore = (
        62 +
            (if (!hasSafeSubIssue) 10 else -10) +
            (if (!hasSafeWmIssue) 7 else -8) +
            (if (hasGrade) 7 else 0) +
            (if (hasSlates) 6 else 0) +
            (if (hasBrandOverlay) 5 else 0) +
            (if (markerCount > 0) 3 else 0)
        ).coerceIn(10, 100)

    val autoFixes = listOf(
        hasSrtIssues,
        duckNeeded && !duckOk,
        zone.isVertical && project.subtitlePosition == "bottom",
        zone.isVertical && project.watermarkUri.isNotBlank() && project.watermarkPosition == "bottom_end"
    ).count { it }

    val neutralScenes = scenes.isNotEmpty() && scenes.all {
        it.brightness == 0f && it.contrast == 1f && it.saturation == 1f
    }
    val needsGradeHint = !hasGrade && neutralScenes

    val overall = ((sceneScore * 0.30) + (audioScore * 0.25) + (subScore * 0.25) + (exportScore * 0.20))
        .toInt()
        .coerceIn(0, 100)

    return StudioReadinessReport(
        overallScore = overall,
        pillars = listOf(
            StudioPillarScore(
                id = "scenes",
                labelAr = "المشاهد",
                labelEn = "Scenes",
                score = sceneScore,
                detailAr = if (scenes.isEmpty()) "فارغ" else "$mediaReadyCount/${scenes.size} وسائط",
                detailEn = if (scenes.isEmpty()) "Empty" else "$mediaReadyCount/${scenes.size} media",
                section = EditorSection.SCENES
            ),
            StudioPillarScore(
                id = "audio",
                labelAr = "الصوت",
                labelEn = "Audio",
                score = audioScore,
                detailAr = if (sfxCount > 0) "$sfxCount مؤثر" else if (hasVoice) "راوٍ جاهز" else "أضف صوتاً",
                detailEn = if (sfxCount > 0) "$sfxCount SFX" else if (hasVoice) "Voice ready" else "Add audio",
                section = EditorSection.AUDIO
            ),
            StudioPillarScore(
                id = "subtitles",
                labelAr = "الترجمة",
                labelEn = "Subtitles",
                score = subScore,
                detailAr = when {
                    hasSrtIssues -> "${srtAudit?.issues?.size ?: 0} ملاحظة"
                    project.subtitlesSrt.isNotBlank() -> "سليمة"
                    else -> "بلا SRT"
                },
                detailEn = when {
                    hasSrtIssues -> "${srtAudit?.issues?.size ?: 0} issues"
                    project.subtitlesSrt.isNotBlank() -> "Healthy"
                    else -> "No SRT"
                },
                section = EditorSection.SUBTITLES
            ),
            StudioPillarScore(
                id = "export",
                labelAr = "الإخراج",
                labelEn = "Export",
                score = exportScore,
                detailAr = if (hasSafeSubIssue || hasSafeWmIssue) "تداخل منطقة" else if (hasGrade) "مُدرَّج لونياً" else "جاهز",
                detailEn = if (hasSafeSubIssue || hasSafeWmIssue) "Safe zone warn" else if (hasGrade) "Graded" else "Ready",
                section = EditorSection.EXPORT
            )
        ),
        autoFixCount = autoFixes,
        needsColorGradeSuggestion = needsGradeHint
    )
}

/**
 * Applies strictly objective, safe, reversible quality improvements across the project:
 * 1) Repairs SRT overlaps/long lines (`autoFixSubtitles`)
 * 2) Enables Smart Sidechain Ducking when both narration and music exist
 * 3) Moves vertical `bottom` subtitles into the Safe Zone (`center`)
 * 4) Moves vertical `bottom_end` watermarks to `top_start`
 */
fun applyStudioAutoPolish(project: VideoProject): AutoPolishResult {
    var updated = project
    val fixesAr = mutableListOf<String>()
    val fixesEn = mutableListOf<String>()

    if (updated.subtitlesSrt.isNotBlank()) {
        val audit = auditSubtitles(updated.subtitlesSrt)
        if (audit.issues.isNotEmpty()) {
            val (fixedSrt, count) = autoFixSubtitles(updated.subtitlesSrt)
            if (count > 0 && fixedSrt != updated.subtitlesSrt) {
                updated = updated.copy(subtitlesSrt = fixedSrt)
                fixesAr += "إصلاح $count ملاحظة في الترجمة"
                fixesEn += "Fixed $count subtitle issue(s)"
            }
        }
    }

    val segments = parseVoiceSegments(updated.voiceSegmentsJson)
    val hasVoice = updated.narrationAudioUri.isNotBlank() || segments.any { !it.presetId.startsWith("sfx_") }
    val hasMusic = updated.musicAudioUri.isNotBlank()
    if (hasVoice && hasMusic && (!updated.ducking || !updated.smartSidechainDuck)) {
        updated = updated.copy(ducking = true, smartSidechainDuck = true)
        fixesAr += "تفعيل الخفض الذكي للموسيقى (Sidechain)"
        fixesEn += "Enabled smart Sidechain ducking"
    }

    val zone = safeZoneForProject(updated)
    if (zone.isVertical && updated.subtitlePosition == "bottom") {
        updated = updated.copy(subtitlePosition = "center")
        fixesAr += "رفع الترجمة إلى المنطقة الآمنة"
        fixesEn += "Lifted subtitles into safe zone"
    }
    if (zone.isVertical && updated.watermarkUri.isNotBlank() && updated.watermarkPosition == "bottom_end") {
        updated = updated.copy(watermarkPosition = "top_start")
        fixesAr += "نقل الشعار إلى أعلى البداية لتجنب أزرار المنصة"
        fixesEn += "Moved watermark away from platform UI"
    }

    if (updated.subtitleFontId.isBlank()) {
        updated = updated.copy(subtitleFontId = "cairo")
        fixesAr += "تعيين خط القاهرة للترجمة"
        fixesEn += "Set default subtitle font to Cairo"
    }

    return AutoPolishResult(updated, fixesAr, fixesEn)
}

/**
 * Unified Liquid Glass 3D card showing the 4-pillar studio coherence score,
 * one-tap Auto-Polish across modules, and direct jump chips into each section.
 */
@Composable
fun StudioReadinessCard(
    project: VideoProject,
    onChange: (VideoProject) -> Unit,
    onNavigate: (EditorSection) -> Unit,
    onMessage: (String) -> Unit
) {
    val report = remember(project) { computeStudioReadiness(project) }
    val accent = StudioPalette.tokens.accentDeep
    val scoreColor = when {
        report.overallScore >= 80 -> Color(0xFF15803D)
        report.overallScore >= 55 -> Color(0xFFB45309)
        else -> MaterialTheme.colorScheme.error
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        highlighted = report.autoFixCount > 0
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
                        if (report.overallScore >= 85) Icons.Default.Verified else Icons.Default.AutoFixHigh,
                        contentDescription = null,
                        tint = scoreColor
                    )
                    Column {
                        Text(
                            tr("مؤشر تماسك وجاهزية المشروع", "Studio Coherence & Readiness"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            tr(
                                "يربط المشاهد والصوت والترجمة والإخراج في فحص واحد",
                                "Unifies scenes, audio, subtitles & export checks"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    color = scoreColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        "${report.overallScore}%",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = scoreColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            LinearProgressIndicator(
                progress = { (report.overallScore / 100f).coerceIn(0f, 1f) },
                color = scoreColor,
                trackColor = scoreColor.copy(alpha = 0.16f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(50))
            )

            // 4 clickable pillar chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                report.pillars.forEach { pillar ->
                    val icon: ImageVector = when (pillar.id) {
                        "scenes" -> Icons.Default.Movie
                        "audio" -> Icons.Default.LibraryMusic
                        "subtitles" -> Icons.Default.Subtitles
                        else -> Icons.Default.SmartDisplay
                    }
                    val pColor = when {
                        pillar.score >= 80 -> Color(0xFF15803D)
                        pillar.score >= 55 -> Color(0xFFB45309)
                        else -> MaterialTheme.colorScheme.error
                    }
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onNavigate(pillar.section) }
                            .testTag("readiness_pillar_${pillar.id}"),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.50f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(icon, contentDescription = null, tint = pColor, modifier = Modifier.size(18.dp))
                            Column {
                                Text(
                                    "${tr(pillar.labelAr, pillar.labelEn)} ${pillar.score}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    tr(pillar.detailAr, pillar.detailEn),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            if (report.autoFixCount > 0 || report.needsColorGradeSuggestion) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (report.autoFixCount > 0) {
                        Button(
                            onClick = {
                                val res = applyStudioAutoPolish(project)
                                if (res.changed) {
                                    onChange(res.project)
                                    onMessage(
                                        tr(
                                            "تم تطبيق: ${res.fixesAppliedAr.joinToString(" • ")}",
                                            "Applied: ${res.fixesAppliedEn.joinToString(" • ")}"
                                        )
                                    )
                                } else {
                                    onMessage(tr("المشروع متماسك ولا يحتاج إصلاحات تلقائية", "Project already looks great"))
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("studio_auto_polish_button")
                        ) {
                            Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr("تحسين شامل (${report.autoFixCount})", "Auto-Polish (${report.autoFixCount})"))
                        }
                    }
                    if (report.needsColorGradeSuggestion) {
                        OutlinedButton(
                            onClick = {
                                onChange(applyColorGradeToScenes(project, "yemeni_gold"))
                                onMessage(tr("طُبّق طابع «ذهبي يمني» لتوحيد ألوان المشاهد", "Applied 'Yemeni Gold' color grade"))
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("studio_apply_grade_hint_button")
                        ) {
                            Icon(Icons.Default.ColorLens, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr("توحيد الألوان", "Unify Color"))
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF15803D).copy(alpha = 0.10f))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF15803D), modifier = Modifier.size(18.dp))
                    Text(
                        tr("كل الأقسام متماسكة وجاهزة للتصدير", "All studio pillars look cohesive and ready"),
                        style = MaterialTheme.typography.bodySmall,
                        color = accent
                    )
                }
            }
        }
    }
}
