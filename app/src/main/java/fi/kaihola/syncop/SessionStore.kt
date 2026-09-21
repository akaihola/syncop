package fi.kaihola.syncop

import android.content.Context
import fi.kaihola.syncop.model.Onset
import fi.kaihola.syncop.model.ClickDensity
import fi.kaihola.syncop.model.MeasurementGrid
import fi.kaihola.syncop.model.SAMPLE_RATE
import fi.kaihola.syncop.model.Session
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

@Serializable
private data class Meta(
    val clicks: List<Long>,
    val onsets: List<Pair<Long, Float?>>,
    val tempo: Int,
    val latencyMs: Int,
    val density: ClickDensity = ClickDensity.QUARTER,
    val measurementGrid: MeasurementGrid = MeasurementGrid.QUARTER,
)

/** Saves and restores the session in the app's private storage and exports it as WAV. */
class SessionStore private constructor(private val directory: File, private val cacheDirectory: File) {
    constructor(context: Context) : this(context.filesDir, context.cacheDir)
    internal constructor(directory: File) : this(directory, directory)

    private var saveVersion = 0L
    private val pcmFile get() = File(directory, "session.pcm")
    private val metaFile get() = File(directory, "session.json")

    fun save(session: Session, tempo: Int, latencyMs: Int, density: ClickDensity, measurementGrid: MeasurementGrid) {
        prepareSave(session, tempo, latencyMs, density, measurementGrid).invoke()
    }

    /** Snapshot a stopped session before the caller starts a background write. */
    @Synchronized
    internal fun prepareSave(session: Session, tempo: Int, latencyMs: Int, density: ClickDensity, measurementGrid: MeasurementGrid): () -> Unit {
        val version = ++saveVersion
        val pcm = session.pcmCopy()
        val meta = Meta(session.clicks.toList(), session.onsets.map { it.frame to it.deviationMs }, tempo, latencyMs, density, measurementGrid)
        return {
            synchronized(this) {
                if (version == saveVersion) {
                    val bytes = ByteBuffer.allocate(pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
                    bytes.asShortBuffer().put(pcm)
                    pcmFile.writeBytes(bytes.array())
                    metaFile.writeText(Json.encodeToString(Meta.serializer(), meta))
                }
            }
        }
    }

    /** Returns (tempo, latencyMs, density) if a session was restored. */
    fun load(session: Session): Quadruple<Int, Int, ClickDensity, MeasurementGrid>? {
        if (!pcmFile.exists() || !metaFile.exists()) return null
        return runCatching {
            val bytes = pcmFile.readBytes()
            val pcm = ShortArray(bytes.size / 2)
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm)
            val meta = Json.decodeFromString(Meta.serializer(), metaFile.readText())
            session.load(pcm, meta.clicks, meta.onsets.map { Onset(it.first, it.second) })
            Quadruple(meta.tempo, meta.latencyMs, meta.density, meta.measurementGrid)
        }.getOrNull()
    }

    @Synchronized
    fun delete() {
        saveVersion++
        pcmFile.delete(); metaFile.delete()
    }

    /** Write a 16-bit mono WAV into the export cache dir and return the file. */
    fun exportWav(session: Session): File {
        val dir = File(cacheDirectory, "export").apply { mkdirs() }
        val file = File(dir, "syncop-recording.wav")
        val pcm = session.pcmCopy()
        val dataBytes = pcm.size * 2
        val buf = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray()).putInt(36 + dataBytes).put("WAVE".toByteArray())
        buf.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(SAMPLE_RATE).putInt(SAMPLE_RATE * 2).putShort(2).putShort(16)
        buf.put("data".toByteArray()).putInt(dataBytes)
        buf.asShortBuffer().put(pcm)
        file.writeBytes(buf.array())
        return file
    }
}

data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
