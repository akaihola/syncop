package fi.kaihola.syncop

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import fi.kaihola.syncop.audio.PlaybackEngine
import fi.kaihola.syncop.audio.RecordEngine
import fi.kaihola.syncop.model.SAMPLE_RATE
import fi.kaihola.syncop.model.ClickDensity
import fi.kaihola.syncop.model.MeasurementGrid
import fi.kaihola.syncop.model.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class Transport { STOPPED, RECORDING, PLAYING }

class SyncopViewModel internal constructor(app: Application, private val store: SessionStore) : AndroidViewModel(app) {
    constructor(app: Application) : this(app, SessionStore(app))
    val session = Session()
    /** The auto latency is a property of the device, so it outlives the session and erase. */
    private val prefs = app.getSharedPreferences("syncop", android.content.Context.MODE_PRIVATE)

    var tempo by mutableIntStateOf(120)
        private set
    var clickDensity by mutableStateOf(ClickDensity.QUARTER)
        private set
    var measurementGrid by mutableStateOf(MeasurementGrid.QUARTER)
        private set
    var transport by mutableStateOf(Transport.STOPPED)
        private set
    /** Session frame under the playhead line. */
    var playhead by mutableLongStateOf(0L)
    /** Bumped whenever the session content changes so the timeline redraws. */
    var revision by mutableIntStateOf(0)
        private set
    var storageMessage by mutableStateOf<String?>(null)
        private set
    private var playbackClicks by mutableStateOf(false)
    var clicksOnPlayback: Boolean
        get() = playbackClicks
        set(value) {
            playbackClicks = value
            prefs.edit().putBoolean("clicks_on_playback", value).apply()
        }
    /** Manual latency offset in ms, added to the auto estimate. */
    private var manualOffset by mutableIntStateOf(0)
    var manualLatencyMs: Int
        get() = manualOffset
        set(value) {
            manualOffset = value.coerceIn(-100, 300)
            prefs.edit().putInt("manual_latency_ms", manualOffset).apply()
        }
    var autoLatencyMs by mutableStateOf<Float?>(null)
        private set
    var hasPermission by mutableStateOf(false)

    internal val totalLatencyFrames: Long
        get() = (((autoLatencyMs ?: 0f) + manualLatencyMs) * SAMPLE_RATE / 1000).toLong().coerceAtLeast(0)

    private val recorder: RecordEngine = RecordEngine(
        session = session,
        tempoBpm = { tempo },
        clickDensity = { clickDensity },
        latencyFrames = { totalLatencyFrames },
        onClick = { f -> synchronized(session) { session.addClick(f) }; bump() },
        onOnset = { f -> synchronized(session) { session.addOnset(f, measurementGrid, clickDensity) }; bump() },
        onBleed = { updateCalibration(recorderCalibration()) },
        onProgress = { f -> playhead = f; bump() },
    )
    private val player: PlaybackEngine = PlaybackEngine(
        session = session,
        withClicks = { clicksOnPlayback },
        onProgress = { f -> playhead = f },
        onFinished = { transport = Transport.STOPPED },
    )

    private fun recorderCalibration(): Float? = recorder.calibrationMs

    internal fun updateCalibration(estimateMs: Float?) {
        if (estimateMs == null) return
        autoLatencyMs = estimateMs
        prefs.edit().putFloat(AUTO_LATENCY_KEY, estimateMs).apply()
    }

    init {
        val restored = store.load(session) { storageMessage = "Cannot load saved recording: ${it.message}" }
        restored?.let { (t, l, d, g) ->
            tempo = t
            manualOffset = l
            clickDensity = d
            measurementGrid = g
        }
        // Preferences take priority over settings from a legacy recording.
        tempo = prefs.getInt("tempo", tempo).coerceIn(MIN_TEMPO, MAX_TEMPO)
        manualOffset = prefs.getInt("manual_latency_ms", manualOffset).coerceIn(-100, 300)
        clickDensity = ClickDensity.entries.firstOrNull { it.name == prefs.getString("density", clickDensity.name) } ?: clickDensity
        measurementGrid = MeasurementGrid.entries.firstOrNull { it.name == prefs.getString("grid", measurementGrid.name) } ?: measurementGrid
        playbackClicks = prefs.getBoolean("clicks_on_playback", false)
        if (restored != null && (measurementGrid != restored.fourth || clickDensity != restored.third)) {
            session.updateOnsetDeviations(measurementGrid, clickDensity)
        }
        if (restored != null && storageMessage != null) storageMessage += " Previous recording restored."
        saveSettings()
        if (prefs.contains(AUTO_LATENCY_KEY)) autoLatencyMs = prefs.getFloat(AUTO_LATENCY_KEY, 0f)
        playhead = session.length
    }

    private fun saveSettings() {
        prefs.edit().putInt("tempo", tempo).putInt("manual_latency_ms", manualLatencyMs)
            .putString("density", clickDensity.name).putString("grid", measurementGrid.name)
            .putBoolean("clicks_on_playback", clicksOnPlayback).apply()
    }

    fun dismissStorageMessage() { storageMessage = null }

    private fun bump() { revision++ }

    fun changeTempo(bpm: Int) { tempo = bpm.coerceIn(MIN_TEMPO, MAX_TEMPO); saveSettings() }
    fun changeClickDensity(density: ClickDensity) {
        if (transport == Transport.STOPPED) { clickDensity = density; saveSettings() }
    }
    fun changeMeasurementGrid(grid: MeasurementGrid) {
        if (transport == Transport.STOPPED) {
            measurementGrid = grid
            saveSettings()
            synchronized(session) { session.updateOnsetDeviations(grid, clickDensity) }
            bump()
        }
    }
    fun nudgeTempo(delta: Int) = changeTempo(tempo + delta)

    fun toggleRecord() {
        when (transport) {
            Transport.RECORDING -> stop()
            Transport.PLAYING -> { stop(); startRecording() }
            Transport.STOPPED -> startRecording()
        }
    }

    fun togglePlay() {
        when (transport) {
            Transport.PLAYING -> stop()
            Transport.RECORDING -> { stop(); startPlayback() }
            Transport.STOPPED -> startPlayback()
        }
    }

    private fun startRecording() {
        if (!hasPermission) return
        playhead = session.length
        transport = Transport.RECORDING
        recorder.start()
    }

    private fun startPlayback() {
        if (session.length == 0L) return
        if (playhead >= session.length) playhead = 0
        transport = Transport.PLAYING
        player.start(playhead)
    }

    fun stop() {
        when (transport) {
            Transport.RECORDING -> { recorder.stop(); persist() }
            Transport.PLAYING -> player.stop()
            Transport.STOPPED -> {}
        }
        transport = Transport.STOPPED
        bump()
    }

    fun erase() {
        stop()
        synchronized(session) { session.clear() }
        playhead = 0
        runStorage("Erasing recording…", "Recording erased", "Cannot erase recording", store.prepareDelete())
        bump()
    }

    fun exportWav(): File = store.exportWav(session)

    internal fun persist() {
        val save = store.prepareSave(session, tempo, manualLatencyMs, clickDensity, measurementGrid)
        runStorage("Saving recording…", "Recording saved", "Cannot save recording", save)
    }

    private var storageOperation = 0L

    private fun runStorage(pending: String, success: String, failure: String, operation: () -> Boolean) {
        val version = ++storageOperation
        storageMessage = pending
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { operation() } }
            if (version == storageOperation) {
                storageMessage = result.fold({ if (it) success else null }, { "$failure: ${it.message}" })
            }
        }
    }

    override fun onCleared() { stop() }

    companion object {
        const val MIN_TEMPO = 1
        const val MAX_TEMPO = 300
        private const val AUTO_LATENCY_KEY = "auto_latency_ms"
    }
}
