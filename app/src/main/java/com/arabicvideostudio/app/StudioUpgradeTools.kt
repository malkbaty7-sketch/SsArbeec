package com.arabicvideostudio.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

// ---------------------------------------------------------------------------
// StudioUpgradeTools — Offline-first, crash-safe productivity & diagnostics:
//  1) Bounded EditorHistoryStack<T> for real Undo / Redo inside the editor
//  2) CustomTemplateStore: save & reapply reusable project style templates
//  3) StudioCacheManager: measure & safely clean cache/exports/recordings
//  4) Smart Assistant bridge: live project diagnostics & 1-tap action list
//  5) Taif <-> TTS Role Planner: map locked characters & dialects to scenes
// ---------------------------------------------------------------------------

// --- 1) Bounded Editor Undo / Redo Stack -----------------------------------

class EditorHistoryStack<T>(
    private val maxSteps: Int = 35
) {
    private val undoStack = ArrayDeque<T>()
    private val redoStack = ArrayDeque<T>()
    private var lastPushMs: Long = 0L

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()
    val undoCount: Int get() = undoStack.size
    val redoCount: Int get() = redoStack.size

    /**
     * Records [previous] before applying a new state.
     * Rapid edits within [coalesceWindowMs] keep the original anchor so typing
     * behaves like a real word-level Undo instead of per-character Undo.
     */
    fun recordBeforeChange(previous: T, nowMs: Long = System.currentTimeMillis(), coalesceWindowMs: Long = 750L) {
        val last = undoStack.lastOrNull()
        if (last == previous) return
        if (undoStack.isNotEmpty() && coalesceWindowMs > 0L && (nowMs - lastPushMs) in 0L until coalesceWindowMs) {
            redoStack.clear()
            lastPushMs = nowMs
            return
        }
        undoStack.addLast(previous)
        while (undoStack.size > maxSteps) {
            undoStack.removeFirst()
        }
        redoStack.clear()
        lastPushMs = nowMs
    }

    /** Undoes the latest change, pushing [current] onto the redo stack. */
    fun undo(current: T): T? {
        if (undoStack.isEmpty()) return null
        val target = undoStack.removeLast()
        redoStack.addLast(current)
        while (redoStack.size > maxSteps) redoStack.removeFirst()
        lastPushMs = 0L
        return target
    }

    /** Redoes the previously undone change, pushing [current] onto undo. */
    fun redo(current: T): T? {
        if (redoStack.isEmpty()) return null
        val target = redoStack.removeLast()
        undoStack.addLast(current)
        while (undoStack.size > maxSteps) undoStack.removeFirst()
        lastPushMs = 0L
        return target
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
        lastPushMs = 0L
    }
}

// --- 2) Reusable Custom Project Templates ----------------------------------

data class CustomProjectTemplate(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val platform: String,
    val resolution: String,
    val fps: Int,
    val style: String,
    val styleLock: String,
    val colorPalette: String,
    val eraEnvironment: String,
    val forbiddenElements: String,
    val subtitleFontId: String,
    val subtitleColor: String,
    val subtitlePosition: String,
    val subtitleBackground: Boolean,
    val subtitleBurnIn: Boolean,
    val ducking: Boolean,
    val smartSidechainDuck: Boolean,
    val duckingLevelPercent: Int,
    val voicePreset: String,
    val voicePitch: Float,
    val voiceRate: Float,
    val voiceEq: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

fun templateFromProject(project: VideoProject, name: String): CustomProjectTemplate =
    CustomProjectTemplate(
        name = name.trim().ifBlank { project.title.ifBlank { "قالب مخصص" } }.take(48),
        platform = project.platform,
        resolution = project.resolution,
        fps = project.fps,
        style = project.style,
        styleLock = project.styleLock,
        colorPalette = project.colorPalette,
        eraEnvironment = project.eraEnvironment,
        forbiddenElements = project.forbiddenElements,
        subtitleFontId = project.subtitleFontId,
        subtitleColor = project.subtitleColor,
        subtitlePosition = project.subtitlePosition,
        subtitleBackground = project.subtitleBackground,
        subtitleBurnIn = project.subtitleBurnIn,
        ducking = project.ducking,
        smartSidechainDuck = project.smartSidechainDuck,
        duckingLevelPercent = project.duckingLevelPercent,
        voicePreset = project.voicePreset,
        voicePitch = project.voicePitch,
        voiceRate = project.voiceRate,
        voiceEq = project.voiceEq
    )

fun applyTemplateToProject(project: VideoProject, t: CustomProjectTemplate): VideoProject =
    project.copy(
        platform = t.platform,
        resolution = t.resolution,
        fps = t.fps.coerceIn(1, 60),
        style = t.style,
        styleLock = t.styleLock,
        colorPalette = t.colorPalette,
        eraEnvironment = t.eraEnvironment,
        forbiddenElements = t.forbiddenElements,
        subtitleFontId = t.subtitleFontId,
        subtitleColor = t.subtitleColor,
        subtitlePosition = t.subtitlePosition,
        subtitleBackground = t.subtitleBackground,
        subtitleBurnIn = t.subtitleBurnIn,
        ducking = t.ducking,
        smartSidechainDuck = t.smartSidechainDuck,
        duckingLevelPercent = t.duckingLevelPercent.coerceIn(0, 100),
        voicePreset = t.voicePreset,
        voicePitch = t.voicePitch.coerceIn(0.5f, 2f),
        voiceRate = t.voiceRate.coerceIn(0.5f, 2f),
        voiceEq = t.voiceEq,
        updatedAt = System.currentTimeMillis()
    )

fun serializeTemplates(list: List<CustomProjectTemplate>): String {
    val arr = JSONArray()
    list.forEach { t ->
        arr.put(
            JSONObject()
                .put("id", t.id)
                .put("name", t.name)
                .put("platform", t.platform)
                .put("resolution", t.resolution)
                .put("fps", t.fps)
                .put("style", t.style)
                .put("styleLock", t.styleLock)
                .put("colorPalette", t.colorPalette)
                .put("eraEnvironment", t.eraEnvironment)
                .put("forbiddenElements", t.forbiddenElements)
                .put("subtitleFontId", t.subtitleFontId)
                .put("subtitleColor", t.subtitleColor)
                .put("subtitlePosition", t.subtitlePosition)
                .put("subtitleBackground", t.subtitleBackground)
                .put("subtitleBurnIn", t.subtitleBurnIn)
                .put("ducking", t.ducking)
                .put("smartSidechainDuck", t.smartSidechainDuck)
                .put("duckingLevelPercent", t.duckingLevelPercent)
                .put("voicePreset", t.voicePreset)
                .put("voicePitch", t.voicePitch.toDouble())
                .put("voiceRate", t.voiceRate.toDouble())
                .put("voiceEq", t.voiceEq)
                .put("createdAtMs", t.createdAtMs)
        )
    }
    return arr.toString()
}

fun parseTemplates(json: String?): List<CustomProjectTemplate> {
    if (json.isNullOrBlank()) return emptyList()
    val (cleaned, _) = safeRepairJsonArray(json)
    return runCatching {
        val arr = JSONArray(cleaned)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            CustomProjectTemplate(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = o.optString("name").ifBlank { "قالب مخصص" },
                platform = o.optString("platform", "YouTube 16:9"),
                resolution = o.optString("resolution", "1080"),
                fps = o.optInt("fps", 30).coerceIn(1, 60),
                style = o.optString("style", "سينمائي واقعي"),
                styleLock = o.optString("styleLock"),
                colorPalette = o.optString("colorPalette"),
                eraEnvironment = o.optString("eraEnvironment"),
                forbiddenElements = o.optString("forbiddenElements"),
                subtitleFontId = o.optString("subtitleFontId", "cairo"),
                subtitleColor = o.optString("subtitleColor", "white"),
                subtitlePosition = o.optString("subtitlePosition", "bottom"),
                subtitleBackground = o.optBoolean("subtitleBackground", true),
                subtitleBurnIn = o.optBoolean("subtitleBurnIn", true),
                ducking = o.optBoolean("ducking", true),
                smartSidechainDuck = o.optBoolean("smartSidechainDuck", true),
                duckingLevelPercent = o.optInt("duckingLevelPercent", 30).coerceIn(0, 100),
                voicePreset = o.optString("voicePreset", "documentary"),
                voicePitch = o.optDouble("voicePitch", 0.92).toFloat().coerceIn(0.5f, 2f),
                voiceRate = o.optDouble("voiceRate", 0.95).toFloat().coerceIn(0.5f, 2f),
                voiceEq = o.optString("voiceEq", "cinematic"),
                createdAtMs = o.optLong("createdAtMs", 0L)
            )
        }
    }.getOrDefault(emptyList())
}

class CustomTemplateStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("studio_custom_templates", Context.MODE_PRIVATE)

    fun load(): List<CustomProjectTemplate> =
        parseTemplates(runCatching { prefs.getString("templates", null) }.getOrNull())

    fun save(list: List<CustomProjectTemplate>) {
        runCatching {
            prefs.edit().putString("templates", serializeTemplates(list.take(30))).apply()
        }
    }

    fun add(template: CustomProjectTemplate): List<CustomProjectTemplate> {
        val next = (listOf(template) + load()).take(30)
        save(next)
        return next
    }

    fun remove(id: String): List<CustomProjectTemplate> {
        val next = load().filterNot { it.id == id }
        save(next)
        return next
    }
}

// --- 3) Safe Cache & Storage Manager ---------------------------------------

data class StudioStorageReport(
    val exportedVideosBytes: Long,
    val exportedVideosCount: Int,
    val tempCacheBytes: Long,
    val recordingsBytes: Long,
    val recordingsCount: Int,
    val totalReclaimableBytes: Long
)

object StudioCacheManager {
    fun inspect(context: Context): StudioStorageReport = runCatching {
        val cacheDir = context.cacheDir
        val files = cacheDir.listFiles().orEmpty()
        var videosBytes = 0L
        var videosCount = 0
        var tempBytes = 0L
        files.forEach { f ->
            if (!isFileInsideDir(f, cacheDir)) return@forEach
            val sz = folderSizeSafe(f)
            if (f.isFile && f.name.endsWith(".mp4", ignoreCase = true)) {
                videosBytes += sz
                videosCount++
            } else {
                tempBytes += sz
            }
        }
        val recDir = File(context.filesDir, "recordings")
        var recBytes = 0L
        var recCount = 0
        if (recDir.exists() && isFileInsideDir(recDir, context.filesDir)) {
            recDir.listFiles().orEmpty().forEach { rf ->
                if (rf.isFile && isFileInsideDir(rf, recDir)) {
                    recBytes += rf.length()
                    recCount++
                }
            }
        }
        StudioStorageReport(
            exportedVideosBytes = videosBytes,
            exportedVideosCount = videosCount,
            tempCacheBytes = tempBytes,
            recordingsBytes = recBytes,
            recordingsCount = recCount,
            totalReclaimableBytes = videosBytes + tempBytes + recBytes
        )
    }.getOrDefault(StudioStorageReport(0L, 0, 0L, 0L, 0, 0L))

    /** Deletes only temporary cache files (leaves exported MP4s & projects intact). */
    fun clearTempCache(context: Context): Int = runCatching {
        val cacheDir = context.cacheDir
        var deleted = 0
        cacheDir.listFiles().orEmpty().forEach { f ->
            if (isFileInsideDir(f, cacheDir) && !(f.isFile && f.name.endsWith(".mp4", ignoreCase = true))) {
                if (f.deleteRecursively()) deleted++
            }
        }
        AudioEnvelopeCache.clear()
        deleted
    }.getOrDefault(0)

    /** Deletes exported MP4 cache files safely (never touches projects.json). */
    fun clearExportedVideos(context: Context): Int = runCatching {
        val cacheDir = context.cacheDir
        var deleted = 0
        cacheDir.listFiles().orEmpty().forEach { f ->
            if (isFileInsideDir(f, cacheDir) && f.isFile && f.name.endsWith(".mp4", ignoreCase = true)) {
                if (f.delete()) deleted++
            }
        }
        deleted
    }.getOrDefault(0)

    /** Deletes temporary voice recordings folder safely. */
    fun clearRecordings(context: Context): Int = runCatching {
        val recDir = File(context.filesDir, "recordings")
        if (!recDir.exists() || !isFileInsideDir(recDir, context.filesDir)) return@runCatching 0
        var deleted = 0
        recDir.listFiles().orEmpty().forEach { rf ->
            if (isFileInsideDir(rf, recDir) && rf.isFile && rf.delete()) deleted++
        }
        deleted
    }.getOrDefault(0)

    private fun folderSizeSafe(f: File): Long {
        if (!f.exists()) return 0L
        if (f.isFile) return f.length()
        return f.listFiles().orEmpty().sumOf { child -> folderSizeSafe(child) }
    }
}

// --- 4) Smart Assistant Project Diagnostics Bridge (Studio50) --------------

data class AssistantProjectInsight(
    val titleAr: String,
    val detailAr: String,
    val targetSection: EditorSection,
    val severity: Int // 2 = blocker, 1 = warning, 0 = tip
)

/**
 * Produces prioritized, actionable insights for the live assistant (Studio50)
 * from the active/latest project without any network call.
 */
fun buildAssistantProjectInsights(project: VideoProject): List<AssistantProjectInsight> {
    val out = mutableListOf<AssistantProjectInsight>()
    if (project.scenes.isEmpty()) {
        out += AssistantProjectInsight(
            "أضف أول مشهد",
            "المشروع فارغ — أضف مشاهد أو استخدم قالب طيف.",
            EditorSection.SCENES,
            2
        )
        return out
    }
    val missingMedia = project.scenes.count { it.imageUri.isBlank() && it.videoUri.isBlank() }
    if (missingMedia > 0) {
        out += AssistantProjectInsight(
            "مشاهد بلا وسائط ($missingMedia)",
            "أرفق صورة أو فيديو للمشاهد الناقصة قبل التصدير.",
            EditorSection.SCENES,
            2
        )
    }
    if (project.subtitlesSrt.isNotBlank()) {
        val audit = auditSubtitles(project.subtitlesSrt)
        if (audit.issues.isNotEmpty()) {
            out += AssistantProjectInsight(
                "ملاحظات في الترجمة (${audit.issues.size})",
                "استخدم زر الإصلاح التلقائي داخل قسم الترجمة لمعالجة التداخل والأسطر الطويلة.",
                EditorSection.SUBTITLES,
                1
            )
        }
    } else if (project.narration.isNotBlank()) {
        out += AssistantProjectInsight(
            "ولّد ترجمة تلقائية",
            "يوجد نص راوٍ دون ملف ترجمة SRT؛ يمكنك توليده وحرقه بخط القاهرة.",
            EditorSection.SUBTITLES,
            0
        )
    }
    if (project.musicAudioUri.isNotBlank() &&
        (project.narrationAudioUri.isNotBlank() || project.voiceSegmentsJson.isNotBlank()) &&
        (!project.ducking || !project.smartSidechainDuck)
    ) {
        out += AssistantProjectInsight(
            "فعّل الخفض الذكي للموسيقى",
            "يتوفر راوٍ وموسيقى؛ تفعيل Sidechain يخفض الموسيقى أثناء الكلام فقط.",
            EditorSection.AUDIO,
            0
        )
    }
    if (project.styleLock.isBlank()) {
        out += AssistantProjectInsight(
            "قفل أسلوب موحّد",
            "أضف قفل أسلوب في البطاقة الإبداعية أو عبر «طيف» لتماسك كل المشاهد.",
            EditorSection.SCENES,
            0
        )
    }
    return out.sortedByDescending { it.severity }
}

// --- 5) Taif <-> TTS Role Planner ------------------------------------------

data class TaifSceneVoicePlan(
    val sceneIndex: Int,
    val sceneTitle: String,
    val roleLabelAr: String,
    val dialectLabelAr: String,
    val presetId: String,
    val pitch: Float,
    val rate: Float,
    val line: String
)

/**
 * Maps scenes in [project] onto a chosen Taif dialect and voice role so TTS
 * generation stays cohesive across an entire episode.
 */
fun taifVoicePlanForProject(
    project: VideoProject,
    dialect: TaifDialect,
    role: TaifVoiceRole
): List<TaifSceneVoicePlan> {
    if (project.scenes.isEmpty()) return emptyList()
    return project.scenes.mapIndexed { idx, scene ->
        val rawLine = scene.voiceText.trim()
            .ifBlank { scene.notes.trim() }
            .ifBlank {
                when (idx) {
                    0 -> dialect.introLineVocalized
                    project.scenes.lastIndex -> dialect.outroLineVocalized
                    else -> scene.title
                }
            }
        TaifSceneVoicePlan(
            sceneIndex = idx,
            sceneTitle = scene.title.ifBlank { "مشهد ${idx + 1}" },
            roleLabelAr = role.labelAr,
            dialectLabelAr = dialect.labelAr,
            presetId = role.presetId,
            pitch = role.pitch.coerceIn(0.5f, 2f),
            rate = role.rate.coerceIn(0.5f, 2f),
            line = rawLine
        )
    }
}
