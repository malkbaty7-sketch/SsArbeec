package com.arabicvideostudio.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID

// ---------------------------------------------------------------------------
// StudioProSeries — Persistent offline Series Bible, Portable Bundles, and
// Crash-Safe Persistent Export Queue (all corruption-shielded & validated).
// ---------------------------------------------------------------------------

// --- 1) Series Bible & Multi-Character Consistency -------------------------

data class SeriesCharacter(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val roleLabel: String = "الراوي",
    val appearance: String = "",
    val clothing: String = "",
    val voicePreset: String = "documentary",
    val pitch: Float = 0.92f,
    val rate: Float = 0.95f
)

data class SeriesProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val nextEpisodeNumber: Int = 1,
    val styleLock: String = "",
    val colorGradePreset: String = "yemeni_gold",
    val subtitleFontId: String = "cairo",
    val characters: List<SeriesCharacter> = emptyList(),
    val episodeTitles: List<String> = emptyList()
)

private fun normalizeArabicForCompare(text: String): Set<String> {
    val cleaned = text.trim()
        .lowercase()
        .replace(Regex("[\\u064B-\\u065F\\u0670\\u0640]"), "")
        .replace(Regex("[إأآا]"), "ا")
        .replace(Regex("ة"), "ه")
        .replace(Regex("ى"), "ي")
        .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
    return cleaned.split(Regex("\\s+")).filter { it.length >= 3 }.toSet()
}

/** Detects past episode titles with high topic overlap (Jaccard >= threshold). */
fun detectSimilarEpisodeTopics(
    candidateTitle: String,
    pastTitles: List<String>,
    threshold: Double = 0.55
): List<String> {
    val candTokens = normalizeArabicForCompare(candidateTitle)
    if (candTokens.isEmpty()) return emptyList()
    return pastTitles.filter { past ->
        val pTokens = normalizeArabicForCompare(past)
        if (pTokens.isEmpty()) false
        else {
            val inter = candTokens.intersect(pTokens).size.toDouble()
            val union = candTokens.union(pTokens).size.toDouble()
            union > 0.0 && (inter / union) >= threshold
        }
    }
}

fun applySeriesToProject(project: VideoProject, series: SeriesProfile): VideoProject {
    val lead = series.characters.firstOrNull()
    val numberedTitle = if (project.title.contains("حلقة")) project.title
    else "${series.name} — حلقة ${series.nextEpisodeNumber}: ${project.title.ifBlank { "جديدة" }}".take(80)
    return applyColorGradeToScenes(
        project.copy(
            title = numberedTitle,
            styleLock = series.styleLock.ifBlank { project.styleLock },
            subtitleFontId = series.subtitleFontId.ifBlank { project.subtitleFontId },
            characterName = lead?.name ?: project.characterName,
            characterAppearance = lead?.appearance ?: project.characterAppearance,
            characterClothing = lead?.clothing ?: project.characterClothing,
            voicePreset = lead?.voicePreset ?: project.voicePreset,
            voicePitch = (lead?.pitch ?: project.voicePitch).coerceIn(0.5f, 2f),
            voiceRate = (lead?.rate ?: project.voiceRate).coerceIn(0.5f, 2f)
        ),
        series.colorGradePreset
    )
}

/** Appends a character to [series] (avoiding exact duplicate names, capped at 12). */
fun addCharacterToSeries(series: SeriesProfile, character: SeriesCharacter): SeriesProfile {
    val cleanName = character.name.trim().ifBlank { return series }
    val normalized = series.characters.filterNot { it.name.trim().equals(cleanName, ignoreCase = true) }
    return series.copy(characters = (normalized + character.copy(name = cleanName)).take(12))
}

/** Removes the character with [characterId] from [series]. */
fun removeCharacterFromSeries(series: SeriesProfile, characterId: String): SeriesProfile =
    series.copy(characters = series.characters.filterNot { it.id == characterId })

fun serializeSeriesList(list: List<SeriesProfile>): String {
    val arr = JSONArray()
    list.forEach { s ->
        val chars = JSONArray()
        s.characters.forEach { c ->
            chars.put(
                JSONObject()
                    .put("id", c.id)
                    .put("name", c.name)
                    .put("roleLabel", c.roleLabel)
                    .put("appearance", c.appearance)
                    .put("clothing", c.clothing)
                    .put("voicePreset", c.voicePreset)
                    .put("pitch", c.pitch.toDouble())
                    .put("rate", c.rate.toDouble())
            )
        }
        val titles = JSONArray().apply { s.episodeTitles.forEach { put(it) } }
        arr.put(
            JSONObject()
                .put("id", s.id)
                .put("name", s.name)
                .put("nextEpisodeNumber", s.nextEpisodeNumber)
                .put("styleLock", s.styleLock)
                .put("colorGradePreset", s.colorGradePreset)
                .put("subtitleFontId", s.subtitleFontId)
                .put("characters", chars)
                .put("episodeTitles", titles)
        )
    }
    return arr.toString()
}

fun parseSeriesList(json: String?): List<SeriesProfile> {
    if (json.isNullOrBlank()) return emptyList()
    val (cleaned, _) = safeRepairJsonArray(json)
    return runCatching {
        val arr = JSONArray(cleaned)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val charArr = o.optJSONArray("characters") ?: JSONArray()
            val chars = (0 until charArr.length()).mapNotNull { j ->
                val co = charArr.optJSONObject(j) ?: return@mapNotNull null
                SeriesCharacter(
                    id = co.optString("id").ifBlank { UUID.randomUUID().toString() },
                    name = co.optString("name").ifBlank { "شخصية" },
                    roleLabel = co.optString("roleLabel", "الراوي"),
                    appearance = co.optString("appearance"),
                    clothing = co.optString("clothing"),
                    voicePreset = co.optString("voicePreset", "documentary"),
                    pitch = co.optDouble("pitch", 0.92).toFloat().coerceIn(0.5f, 2f),
                    rate = co.optDouble("rate", 0.95).toFloat().coerceIn(0.5f, 2f)
                )
            }
            val titleArr = o.optJSONArray("episodeTitles") ?: JSONArray()
            val titles = (0 until titleArr.length()).mapNotNull { j ->
                titleArr.optString(j).takeIf { it.isNotBlank() }
            }
            SeriesProfile(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = o.optString("name").ifBlank { "سلسلة" },
                nextEpisodeNumber = o.optInt("nextEpisodeNumber", 1).coerceIn(1, 9999),
                styleLock = o.optString("styleLock"),
                colorGradePreset = o.optString("colorGradePreset", "yemeni_gold"),
                subtitleFontId = o.optString("subtitleFontId", "cairo"),
                characters = chars,
                episodeTitles = titles
            )
        }
    }.getOrDefault(emptyList())
}

class SeriesBibleStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("studio_series_bible", Context.MODE_PRIVATE)

    fun load(): List<SeriesProfile> =
        parseSeriesList(runCatching { prefs.getString("series", null) }.getOrNull())

    fun save(list: List<SeriesProfile>) {
        runCatching {
            prefs.edit().putString("series", serializeSeriesList(list.take(40))).apply()
        }
    }

    fun upsert(profile: SeriesProfile): List<SeriesProfile> {
        val current = load()
        val exists = current.any { it.id == profile.id }
        val next = if (exists) current.map { if (it.id == profile.id) profile else it }
        else (listOf(profile) + current).take(40)
        save(next)
        return next
    }

    fun remove(id: String): List<SeriesProfile> {
        val next = load().filterNot { it.id == id }
        save(next)
        return next
    }
}

// --- 2) Portable Project Bundle (.avs.json) with SHA-256 Integrity Check ---

private fun sha256Hex(text: String): String = runCatching {
    val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
    digest.joinToString("") { "%02x".format(it) }
}.getOrDefault("")

/**
 * Exports a self-contained portable bundle JSON including project state,
 * generated chapters, prompt pack, subtitle audit, and SHA-256 checksum.
 */
fun exportPortableProjectBundle(project: VideoProject): String {
    val payload = serializeProjects(listOf(project))
    val checksum = sha256Hex(payload)
    val audit = auditSubtitles(project.subtitlesSrt)
    return JSONObject()
        .put("format", "avs_bundle_v1")
        .put("exportedAtMs", System.currentTimeMillis())
        .put("checksumSha256", checksum)
        .put("title", project.title)
        .put("chapters", generateYouTubeChapters(project))
        .put("promptPack", runCatching { buildPromptPack(project) }.getOrDefault(""))
        .put("subtitleHealth", audit.healthPercent)
        .put("projectPayload", payload)
        .toString()
}

data class BundleImportResult(
    val project: VideoProject,
    val verifiedChecksum: Boolean,
    val chapters: String
)

/**
 * Safely parses & validates a portable bundle JSON. Always assigns fresh UUIDs
 * so importing never overwrites an existing project in the user's library.
 */
fun importPortableProjectBundle(rawJson: String): Result<BundleImportResult> = runCatching {
    require(rawJson.length <= 8 * 1024 * 1024) { "حجم الحزمة يتجاوز الحد الآمن" }
    val root = JSONObject(rawJson)
    val format = root.optString("format")
    require(format == "avs_bundle_v1") { "صيغة الحزمة غير مدعومة" }
    val payload = root.getString("projectPayload")
    val expectedHash = root.optString("checksumSha256")
    val verified = expectedHash.isNotBlank() && sha256Hex(payload).equals(expectedHash, ignoreCase = true)
    val parsed = parseProjects(payload).firstOrNull()
        ?: error("لا يوجد مشروع صالح داخل الحزمة")
    val cloned = parsed.copy(
        id = UUID.randomUUID().toString(),
        scenes = parsed.scenes.map { it.copy(id = UUID.randomUUID().toString()) },
        updatedAt = System.currentTimeMillis()
    )
    BundleImportResult(
        project = sanitizeProjects41(listOf(cloned)).first(),
        verifiedChecksum = verified,
        chapters = root.optString("chapters")
    )
}

// --- 3) Crash-Safe Persistent Export Queue ---------------------------------

class PersistentExportQueueStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("studio_export_queue", Context.MODE_PRIVATE)

    fun loadIds(): List<String> = runCatching {
        val raw = prefs.getString("queue_ids", null) ?: return@runCatching emptyList()
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { id -> id.isNotBlank() } }
    }.getOrDefault(emptyList())

    fun saveIds(ids: List<String>) {
        runCatching {
            val arr = JSONArray().apply { ids.distinct().take(50).forEach { put(it) } }
            prefs.edit().putString("queue_ids", arr.toString()).apply()
        }
    }

    fun enqueue(projectId: String): List<String> {
        if (projectId.isBlank()) return loadIds()
        val next = (loadIds() + projectId).distinct().take(50)
        saveIds(next)
        return next
    }

    fun remove(projectId: String): List<String> {
        val next = loadIds().filterNot { it == projectId }
        saveIds(next)
        return next
    }

    fun clear() {
        runCatching { prefs.edit().remove("queue_ids").apply() }
    }
}
