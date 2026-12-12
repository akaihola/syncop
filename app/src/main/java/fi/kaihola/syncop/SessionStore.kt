package fi.kaihola.syncop

import android.content.Context
import fi.kaihola.syncop.model.RecordingRun
import fi.kaihola.syncop.model.Onset
import fi.kaihola.syncop.model.ClickDensity
import fi.kaihola.syncop.model.MeasurementGrid
import fi.kaihola.syncop.model.SAMPLE_RATE
import fi.kaihola.syncop.model.Session
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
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
    val frames: Int? = null,
    val sampleRate: Int = SAMPLE_RATE,
    val channels: Int = 1,
    val bitsPerSample: Int = 16,
    val runs: List<RecordingRun> = emptyList(),
    val legacyDensity: ClickDensity? = null,
)

@Serializable
private data class Manifest(val current: String? = null, val previous: String? = null)

/** Saves and restores the session in private storage and exports it as WAV. */
class SessionStore private constructor(private val directory: File, private val cacheDirectory: File) {
    constructor(context: Context) : this(context.filesDir, context.cacheDir)
    internal constructor(directory: File) : this(directory, directory)

    private val stateLock = Any()
    private val writeLock = Any()
    private var saveVersion = 0L
    private var eraseVersion = 0L
    private var erasedVersion = 0L
    // Tests can stop or fail a write at each durable file boundary.
    internal var afterWrite: (String) -> Unit = {}
    private val manifestFile get() = File(directory, "session-manifest.json")
    private val exportDirectory get() = File(cacheDirectory, "export")

    private fun nextVersion(): Long = synchronized(stateLock) { ++saveVersion }
    private fun isCurrent(version: Long): Boolean = synchronized(stateLock) { version == saveVersion }

    /** Retain a stable view of the stopped session without copying audio. */
    internal fun prepareSave(session: Session, tempo: Int, latencyMs: Int, density: ClickDensity, measurementGrid: MeasurementGrid): () -> Boolean {
        val version = nextVersion()
        val snapshot = session.snapshot()
        // Output can queue a final click after the last captured input frame.
        val clicks = snapshot.clicks.filter { it < snapshot.length }
        val meta = Meta(clicks, snapshot.onsets.map { it.frame to it.deviationMs }, tempo, latencyMs, density, measurementGrid, snapshot.length.toInt(), runs = snapshot.runs, legacyDensity = snapshot.legacyDensity ?: density)
        return write@{
            synchronized(writeLock) {
                if (!isCurrent(version)) return@write false
                if (!applyPendingErase()) return@write false
                val generation = "session-" + UUID.randomUUID().toString()
                FileOutputStream(File(directory, "$generation.pcm")).use { stream ->
                    writePcm(snapshot, stream)
                    stream.fd.sync()
                }
                afterWrite("pcm")
                writeFile(File(directory, "$generation.json"), Json.encodeToString(Meta.serializer(), meta).toByteArray())
                afterWrite("metadata")
                readGeneration(generation, false) // Verify the pair before publication.
                val previous = validCurrentGeneration()
                val published = publish(Manifest(generation, previous), version)
                if (published) cleanup(setOfNotNull(generation, previous))
                published
            }
        }
    }

    private fun writeFile(file: File, bytes: ByteArray) {
        FileOutputStream(file).use { stream -> stream.write(bytes); stream.fd.sync() }
    }

    private fun readManifest(): Manifest = Json.decodeFromString(Manifest.serializer(), manifestFile.readText())

    private fun validCurrentGeneration(): String? {
        if (!manifestFile.exists()) return null
        val manifest = readManifest()
        return listOfNotNull(manifest.current, manifest.previous).firstOrNull {
            runCatching { readGeneration(it, false) }.isSuccess
        }
    }

    private fun publish(manifest: Manifest, version: Long, erase: Boolean = false): Boolean {
        val temp = File(directory, "manifest-" + UUID.randomUUID() + ".tmp")
        try {
            writeFile(temp, Json.encodeToString(Manifest.serializer(), manifest).toByteArray())
            afterWrite("manifest")
            // Only the rename shares a lock with prepareSave and prepareDelete.
            val published = synchronized(stateLock) {
                if (if (erase) version != eraseVersion else version != saveVersion) false else {
                    Files.move(temp.toPath(), manifestFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                    true
                }
            }
            if (published) FileChannel.open(directory.toPath(), StandardOpenOption.READ).use { it.force(true) }
            return published
        } finally {
            if (temp.exists()) check(temp.delete()) { "Cannot remove temporary manifest" }
        }
    }

    internal var beforeRead: () -> Unit = {}

    private fun readGeneration(generation: String?, readAudio: Boolean = true): Pair<Session, Meta> {
        beforeRead()
        require(generation == null || Regex("session-[0-9a-f-]{36}").matches(generation)) { "Invalid generation name" }
        val stem = generation ?: "session"
        val meta = Json.decodeFromString(Meta.serializer(), File(directory, "$stem.json").readText())
        val file = File(directory, "$stem.pcm")
        val size = file.length()
        require(size % 2 == 0L && size <= Int.MAX_VALUE && file.isFile) { "Invalid PCM length" }
        require(meta.sampleRate == SAMPLE_RATE && meta.channels == 1 && meta.bitsPerSample == 16) { "Unsupported sample format" }
        require((generation == null && meta.frames == null) || meta.frames?.toLong()?.times(2) == size) { "PCM length does not match metadata" }
        val frames = size / 2
        require(meta.tempo in 1..300 && meta.latencyMs in -100..300) { "Invalid session settings" }
        require(meta.clicks.all { it in 0 until frames } && meta.clicks.zipWithNext().all { (a, b) -> a < b }) { "Invalid click order or range" }
        require(meta.onsets.all { it.first in 0 until frames && (it.second == null || it.second!!.isFinite()) }) { "Invalid attack marker" }
        require(meta.runs.all { run ->
            run.startFrame >= 0 && run.startFrame < run.endFrame && run.endFrame <= frames &&
                run.firstClickFrame == meta.clicks.firstOrNull { it in run.startFrame until run.endFrame }
        } && meta.runs.zipWithNext().all { (a, b) -> a.endFrame <= b.startFrame }) { "Invalid recording runs" }
        val session = Session()
        java.io.DataInputStream(file.inputStream().buffered()).use { input ->
            val block = ShortArray(8192)
            val bytes = ByteArray(block.size * 2)
            var remaining = frames
            while (remaining > 0) {
                val count = minOf(block.size.toLong(), remaining).toInt()
                input.readFully(bytes, 0, count * 2)
                if (readAudio) {
                    ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(block, 0, count)
                    session.append(block, count)
                }
                remaining -= count
            }
            require(input.read() == -1) { "PCM changed during load" }
        }
        if (readAudio) {
            session.clicks.addAll(meta.clicks)
            session.onsets.addAll(meta.onsets.map { Onset(it.first, it.second) }.sortedBy { it.frame })
            session.runs.addAll(meta.runs)
            session.legacyDensity = meta.legacyDensity ?: meta.density
        }
        return session to meta
    }

    /** Remove expired exports. Report damaged data and try the previous complete pair. */
    fun load(session: Session, onError: (Exception) -> Unit = { throw it }): Quadruple<Int, Int, ClickDensity, MeasurementGrid>? {
        synchronized(writeLock) {
            pruneExports()
            val candidates = if (manifestFile.exists()) {
                val manifest = try { readManifest() } catch (error: Exception) { onError(error); return null }
                if (manifest.current == null) return null // A published erase blocks legacy recovery.
                listOfNotNull(manifest.current, manifest.previous)
            } else {
                if (!File(directory, "session.pcm").exists() && !File(directory, "session.json").exists()) return null
                listOf(null)
            }
            for (generation in candidates) {
                val data = try { readGeneration(generation) } catch (error: Exception) { onError(error); continue }
                val (pcm, meta) = data
                session.replaceWith(pcm)
                return Quadruple(meta.tempo, meta.latencyMs, meta.density, meta.measurementGrid)
            }
            return null
        }
    }

    /** Invalidate queued writes now; publish the erase on a worker. */
    internal fun prepareDelete(): () -> Boolean {
        synchronized(stateLock) { eraseVersion = ++saveVersion }
        return {
            synchronized(writeLock) { applyPendingErase() }
        }
    }

    private fun applyPendingErase(): Boolean {
        val version = synchronized(stateLock) { eraseVersion }
        if (version <= erasedVersion) return true
        if (!publish(Manifest(), version, erase = true)) return false
        cleanup(emptySet())
        val exports = exportDirectory
        if (exports.exists()) {
            val files = checkNotNull(exports.listFiles()) { "Cannot list cached exports" }
            for (file in files) {
                check(file.delete() || !file.exists()) { "Cannot delete ${file.name}" }
            }
        }
        erasedVersion = version
        return true
    }

    fun delete() { prepareDelete().invoke() }

    private fun cleanup(keep: Set<String>) {
        val files = checkNotNull(directory.listFiles()) { "Cannot list saved sessions" }
        for (file in files) {
            val stem = file.name.substringBeforeLast('.')
            if ((file.name == "session.pcm" || file.name == "session.json" ||
                    Regex("session-[0-9a-f-]{36}\\.(pcm|json)").matches(file.name)) && stem !in keep) {
                check(file.delete()) { "Cannot delete ${file.name}" }
            }
        }
    }

    private fun pruneExports() {
        val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        for (file in exportDirectory.listFiles().orEmpty()) {
            if (file.lastModified() <= cutoff) file.delete()
        }
    }

    /** Write a new 16-bit mono WAV in the export cache. */
    fun exportWav(session: Session): File = synchronized(writeLock) {
        pruneExports()
        val snapshot = session.snapshot()
        val dataBytes = Math.multiplyExact(snapshot.length.toInt(), 2)
        val buf = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray()).putInt(36 + dataBytes).put("WAVE".toByteArray())
        buf.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(SAMPLE_RATE).putInt(SAMPLE_RATE * 2).putShort(2).putShort(16)
        buf.put("data".toByteArray()).putInt(dataBytes)
        val dir = exportDirectory.apply { mkdirs() }
        val file = File.createTempFile("syncop-recording-", ".wav", dir)
        var complete = false
        try {
            FileOutputStream(file).use { stream ->
                stream.write(buf.array())
                writePcm(snapshot, stream)
            }
            complete = true
            file
        } finally {
            if (!complete) file.delete()
        }
    }

    internal var beforePcmWrite: () -> Unit = {}

    private fun writePcm(session: Session, stream: java.io.OutputStream) {
        val samples = ShortArray(8192)
        val bytes = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        var frame = 0L
        while (frame < session.length) {
            beforePcmWrite()
            val count = minOf(samples.size.toLong(), session.length - frame).toInt()
            session.read(frame, samples, count)
            bytes.clear()
            bytes.asShortBuffer().put(samples, 0, count)
            stream.write(bytes.array(), 0, count * 2)
            frame += count
        }
    }
}

data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
