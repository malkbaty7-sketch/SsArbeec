package com.arabicvideostudio.app

import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

// ---------------------------------------------------------------------------
// StudioProAudio — Real offline audio mastering & podcast services:
//  1) Procedural WAV SFX synthesizer (Whoosh, Pulse, Chime, Click) — 0 bloat
//  2) Real A/B DSP mini-preview WAV renderer (raw vs enhanced)
//  3) Real Media3 audio-only Podcast M4A exporter (AAC, local cacheDir)
// ---------------------------------------------------------------------------

enum class ProceduralSfxKind(val id: String, val labelAr: String, val labelEn: String, val durationMs: Int) {
    WHOOSH("whoosh", "انتقال هوائي (Whoosh)", "Whoosh", 420),
    PULSE("pulse", "نبضة سينمائية", "Cinematic Pulse", 520),
    CHIME("chime", "نغمة كشف / خاتمة", "Reveal Chime", 750),
    CLICK("click", "نقرة تأكيد", "Accent Click", 95)
}

/** Synthesizes 16-bit mono PCM samples mathematically for [kind]. */
fun synthesizeSfxSamples(kind: ProceduralSfxKind, sampleRate: Int = 44100): ShortArray {
    val sr = sampleRate.coerceIn(16000, 48000)
    val count = max(1, (sr * kind.durationMs) / 1000)
    val out = ShortArray(count)
    val rng = Random(42)

    when (kind) {
        ProceduralSfxKind.WHOOSH -> {
            var lp = 0f
            for (i in 0 until count) {
                val t = i.toFloat() / count
                val env = sin(t * PI).toFloat()
                val cutoff = (0.04f + 0.35f * sin(t * PI).toFloat()).coerceIn(0.02f, 0.48f)
                val noise = rng.nextFloat() * 2f - 1f
                lp += cutoff * (noise - lp)
                out[i] = (lp * env * 22_000f).toInt().coerceIn(-32767, 32767).toShort()
            }
        }
        ProceduralSfxKind.PULSE -> {
            var phase = 0.0
            for (i in 0 until count) {
                val t = i.toFloat() / count
                val freq = 115.0 - 65.0 * t
                phase += (2.0 * PI * freq) / sr
                val env = exp(-4.8 * t).toFloat() * min(1f, t * 25f)
                val sample = sin(phase).toFloat() * 0.85f + sin(phase * 2.0).toFloat() * 0.15f
                out[i] = (sample * env * 26_000f).toInt().coerceIn(-32767, 32767).toShort()
            }
        }
        ProceduralSfxKind.CHIME -> {
            val freqs = listOf(523.25, 659.25, 783.99, 1046.5) // C major bright chord
            for (i in 0 until count) {
                val sec = i.toDouble() / sr
                val t = i.toFloat() / count
                val env = exp(-3.6 * t).toFloat() * min(1f, t * 50f)
                var sum = 0.0
                freqs.forEachIndexed { idx, f ->
                    val delay = idx * 0.035
                    if (sec >= delay) {
                        val local = sec - delay
                        sum += sin(2.0 * PI * f * local) * (0.32 / (idx * 0.35 + 1.0))
                    }
                }
                out[i] = (sum * env * 24_000f).toInt().coerceIn(-32767, 32767).toShort()
            }
        }
        ProceduralSfxKind.CLICK -> {
            for (i in 0 until count) {
                val t = i.toFloat() / count
                val env = exp(-14.0 * t).toFloat()
                val tone = sin(2.0 * PI * 1450.0 * i / sr).toFloat()
                val snap = (rng.nextFloat() * 2f - 1f) * 0.25f * exp(-28.0 * t).toFloat()
                out[i] = ((tone * 0.75f + snap) * env * 24_000f).toInt().coerceIn(-32767, 32767).toShort()
            }
        }
    }
    return out
}

/** Encodes 16-bit mono PCM samples into a valid RIFF/WAV byte array. */
fun encodeMonoWav(samples: ShortArray, sampleRate: Int = 44100): ByteArray {
    val dataSize = samples.size * 2
    val out = ByteArrayOutputStream(44 + dataSize)
    val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray(Charsets.US_ASCII))
        putInt(36 + dataSize)
        put("WAVE".toByteArray(Charsets.US_ASCII))
        put("fmt ".toByteArray(Charsets.US_ASCII))
        putInt(16) // PCM chunk size
        putShort(1) // AudioFormat PCM
        putShort(1) // Channels: mono
        putInt(sampleRate)
        putInt(sampleRate * 2) // Byte rate
        putShort(2) // Block align
        putShort(16) // Bits per sample
        put("data".toByteArray(Charsets.US_ASCII))
        putInt(dataSize)
    }
    out.write(header.array())
    val pcm = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
    samples.forEach { pcm.putShort(it) }
    out.write(pcm.array())
    return out.toByteArray()
}

/** Generates (or reuses cached) real WAV file for [kind] inside cacheDir/sfx/. */
fun ensureProceduralSfxFile(context: Context, kind: ProceduralSfxKind): File? = runCatching {
    val dir = File(context.cacheDir, "sfx").apply { mkdirs() }
    val out = File(dir, "sfx_${kind.id}.wav")
    if (!isFileInsideDir(out, context.cacheDir)) return@runCatching null
    if (!out.exists() || out.length() < 100L) {
        val wav = encodeMonoWav(synthesizeSfxSamples(kind))
        FileOutputStream(out).use { it.write(wav) }
    }
    out
}.getOrNull()

/** Persists a procedural SFX WAV inside filesDir/sfx so project segments survive cache cleanup. */
fun ensurePersistentSfxFile(context: Context, kind: ProceduralSfxKind): File? = runCatching {
    val dir = File(context.filesDir, "sfx").apply { mkdirs() }
    val out = File(dir, "sfx_${kind.id}.wav")
    if (!isFileInsideDir(out, context.filesDir)) return@runCatching null
    if (!out.exists() || out.length() < 100L) {
        val wav = encodeMonoWav(synthesizeSfxSamples(kind))
        FileOutputStream(out).use { it.write(wav) }
    }
    out
}.getOrNull()

/** Appends a real [VoiceSegment] referencing a procedural SFX at [offsetSec]. */
fun appendSfxSegmentToProject(
    project: VideoProject,
    kind: ProceduralSfxKind,
    sfxUri: String,
    offsetSec: Float,
    sceneId: String = ""
): VideoProject {
    val current = parseVoiceSegments(project.voiceSegmentsJson)
    val next = current + VoiceSegment(
        sceneId = sceneId,
        title = "مؤثر: ${kind.labelAr}",
        uri = sfxUri,
        offsetSec = offsetSec.coerceAtLeast(0f),
        volume = 0.8f,
        presetId = "sfx_${kind.id}"
    )
    return project.copy(voiceSegmentsJson = serializeVoiceSegments(next))
}

/**
 * Decodes up to 4 seconds of the user's real narration audio URI into a mono PCM
 * snippet WAV (either Raw A or DSP-Enhanced B) for true A/B listening preview.
 */
fun renderNarrationAbSnippetFile(
    context: Context,
    uriString: String,
    enhanced: Boolean,
    maxSec: Int = 4,
    presetId: String = "podcast_warm"
): File? = runCatching {
    if (uriString.isBlank()) return@runCatching null
    val extractor = android.media.MediaExtractor()
    var codec: android.media.MediaCodec? = null
    try {
        extractor.setDataSource(context.applicationContext, Uri.parse(uriString), null)
        var trackIndex = -1
        var format: android.media.MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            val mime = f.getString(android.media.MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("audio/")) {
                trackIndex = i; format = f; break
            }
        }
        if (trackIndex < 0 || format == null) return@runCatching null
        val mime = format.getString(android.media.MediaFormat.KEY_MIME) ?: return@runCatching null
        val sr = if (format.containsKey(android.media.MediaFormat.KEY_SAMPLE_RATE))
            format.getInteger(android.media.MediaFormat.KEY_SAMPLE_RATE).coerceIn(16000, 48000) else 44100
        val ch = if (format.containsKey(android.media.MediaFormat.KEY_CHANNEL_COUNT))
            format.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8) else 1
        val maxSamples = maxSec.coerceIn(1, 6) * sr
        val collected = ShortArray(maxSamples)
        var written = 0

        extractor.selectTrack(trackIndex)
        codec = android.media.MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        val info = android.media.MediaCodec.BufferInfo()
        var inDone = false
        var outDone = false
        val startedMs = System.currentTimeMillis()
        while (!outDone && written < maxSamples && System.currentTimeMillis() - startedMs < 4_000L) {
            if (!inDone) {
                val inIdx = codec.dequeueInputBuffer(10_000L)
                if (inIdx >= 0) {
                    val buf = codec.getInputBuffer(inIdx)
                    if (buf != null) {
                        val read = extractor.readSampleData(buf, 0)
                        if (read < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inDone = true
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
                    val sBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    val frames = sBuf.remaining() / ch
                    for (f in 0 until frames) {
                        if (written >= maxSamples) break
                        var mono = 0
                        for (c in 0 until ch) mono += sBuf.get().toInt()
                        collected[written++] = (mono / ch).coerceIn(-32767, 32767).toShort()
                    }
                }
                codec.releaseOutputBuffer(outIdx, false)
                if ((info.flags and android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true
            } else if (outIdx == android.media.MediaCodec.INFO_TRY_AGAIN_LATER && inDone) break
        }
        if (written < 100) return@runCatching null
        val trimmed = collected.copyOf(written)
        val finalSamples = if (enhanced) {
            val activePreset = if (presetId.isBlank() || presetId == "none") "podcast_warm" else presetId
            applyVoiceEqDsp(trimmed, sr, activePreset)
        } else {
            applyQuickDspToSamples(trimmed, false)
        }
        val dir = File(context.cacheDir, "sfx").apply { mkdirs() }
        val outFile = File(dir, if (enhanced) "ab_voice_enhanced.wav" else "ab_voice_raw.wav")
        if (!isFileInsideDir(outFile, context.cacheDir)) return@runCatching null
        FileOutputStream(outFile).use { it.write(encodeMonoWav(finalSamples, sr)) }
        outFile
    } finally {
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        runCatching { extractor.release() }
    }
}.getOrNull()

/** Plays a local file safely with auto-release on completion or error. */
fun playLocalPreviewFile(file: File, onDone: () -> Unit = {}): Boolean = runCatching {
    if (!file.exists()) return@runCatching false
    val mp = MediaPlayer()
    mp.setDataSource(file.absolutePath)
    mp.setOnCompletionListener {
        runCatching { it.release() }
        onDone()
    }
    mp.setOnErrorListener { player, _, _ ->
        runCatching { player.release() }
        onDone()
        true
    }
    mp.prepare()
    mp.start()
    true
}.getOrDefault(false)

/**
 * Applies real soft-compression + presence lift on PCM samples for A/B preview
 * comparison so users hear real audio enhancement immediately.
 */
fun applyQuickDspToSamples(raw: ShortArray, enhanced: Boolean): ShortArray {
    if (!enhanced || raw.isEmpty()) return raw
    val out = ShortArray(raw.size)
    var prev = 0f
    for (i in raw.indices) {
        val x = raw[i] / 32768f
        // Gentle high-frequency presence lift + soft tanh-style saturation compressor
        val presence = x + (x - prev) * 0.25f
        prev = x
        val driven = presence * 1.45f
        val compressed = driven / (1f + abs(driven) * 0.55f)
        out[i] = (compressed * 31_000f).toInt().coerceIn(-32767, 32767).toShort()
    }
    return out
}

/**
 * Real Media3 audio-only Podcast exporter (.m4a AAC) into cacheDir.
 * Merges narration + voice segments + ducked music into a shareable audio episode.
 */
@androidx.annotation.OptIn(UnstableApi::class)
fun exportPodcastAudioM4a(
    context: Context,
    project: VideoProject,
    smartDuckEnvelope: FloatArray = FloatArray(0),
    onStatus: (String) -> Unit,
    onComplete: (File) -> Unit,
    onFailure: (String) -> Unit
): Transformer? = runCatching {
    val totalDurationMs = max(1000L, project.scenes.sumOf { it.duration } * 1000L)
    val sequences = mutableListOf<EditedMediaItemSequence>()

    fun addAudioTrack(uriStr: String, offsetSec: Int, loop: Boolean, extra: List<AudioProcessor> = emptyList()) {
        val item = MediaItem.Builder()
            .setUri(Uri.parse(uriStr))
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(0L)
                    .setEndPositionMs(totalDurationMs)
                    .build()
            ).build()
        val eb = EditedMediaItem.Builder(item).setRemoveVideo(true)
        if (extra.isNotEmpty()) eb.setEffects(Effects(extra, emptyList()))
        val sb = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO))
        if (offsetSec > 0) sb.addGap(offsetSec * 1_000_000L)
        sb.addItem(eb.build())
        if (loop) sb.setIsLooping(true)
        sequences += sb.build()
    }

    val hasNarr = uriReadable(context, project.narrationAudioUri)
    if (hasNarr) {
        addAudioTrack(
            project.narrationAudioUri,
            project.narrationOffsetSec,
            loop = false,
            extra = voiceDspProcessors(project)
        )
    }
    val segments = parseVoiceSegments(project.voiceSegmentsJson)
        .filter { uriReadable(context, it.uri) }
    segments.forEach { seg ->
        addAudioTrack(seg.uri, seg.offsetSec.toInt(), loop = false, extra = voiceDspProcessors(project))
    }
    if (uriReadable(context, project.musicAudioUri)) {
        val duck = if (project.ducking && (hasNarr || segments.isNotEmpty()) && smartDuckEnvelope.isNotEmpty()) {
            listOf(SmartDuckAudioProcessor(smartDuckEnvelope, project.narrationOffsetSec * 1000L))
        } else emptyList()
        addAudioTrack(project.musicAudioUri, project.musicOffsetSec, loop = true, extra = duck)
    }

    if (sequences.isEmpty()) {
        onFailure("لا يوجد أي مسار صوتي (راوٍ أو موسيقى) لتصدير البودكاست")
        return@runCatching null
    }

    val outFile = File(context.cacheDir, "arabic_podcast_${System.currentTimeMillis()}.m4a")
    val composition = Composition.Builder(sequences).build()
    onStatus("جارٍ تصدير نسخة البودكاست الصوتية M4A…")
    val mainHandler = Handler(Looper.getMainLooper())
    val transformer = Transformer.Builder(context)
        .setAudioMimeType(MimeTypes.AUDIO_AAC)
        .addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                mainHandler.post { onComplete(outFile) }
            }

            override fun onError(
                composition: Composition,
                exportResult: ExportResult,
                exportException: ExportException
            ) {
                mainHandler.post {
                    onFailure("تعذر تصدير البودكاست: ${exportException.localizedMessage ?: "خطأ غير معروف"}")
                }
            }
        })
        .build()
    transformer.start(composition, outFile.absolutePath)
    transformer
}.getOrElse {
    onFailure("تعذر بدء تصدير البودكاست: ${it.localizedMessage ?: "خطأ غير معروف"}")
    null
}
