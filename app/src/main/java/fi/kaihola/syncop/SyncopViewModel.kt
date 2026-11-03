package fi.kaihola.syncop

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import fi.kaihola.syncop.audio.AudioInput
import fi.kaihola.syncop.audio.AudioOutput
import fi.kaihola.syncop.audio.AndroidAudio
import fi.kaihola.syncop.audio.RunState
import fi.kaihola.syncop.audio.RunStatus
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

enum class Transport { STOPPED, STARTING, RECORDING, PLAYING, STOPPING }

class SyncopViewModel internal constructor(
    app: Application,
    private val store: SessionStore,
    inputFactory: () -> AudioInput = { AndroidAudio.input() },
    outputFactory: (Boolean) -> AudioOutput = { AndroidAudio.output(it) },
) : AndroidViewModel(app) {
    constructor(app: Application) : this(app, SessionStore(app))
    val session = Session()
    var loading by mutableStateOf(true)
        private set
    var exporting by mutableStateOf(false)
        private set
    val storageBusy: Boolean get() = loading || exporting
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

    var audioMessage by mutableStateOf<String?>(null)
        private set
    private var activeMode: Transport? = null
    private var afterStop: (() -> Unit)? = null

    private val recorder: RecordEngine = RecordEngine(
        session = session,
        tempoBpm = { tempo },
        clickDensity = { clickDensity },
        latencyFrames = { totalLatencyFrames },
        onClick = { f -> synchronized(session) { session.addClick(f) }; viewModelScope.launch { bump() } },
        onOnset = { f -> synchronized(session) { session.addOnset(f, measurementGrid, clickDensity) }; viewModelScope.launch { bump() } },
        onCalibration = { estimate -> viewModelScope.launch { updateCalibration(estimate) } },
        onProgress = { f -> viewModelScope.launch { playhead = f; bump() } },
        onState = { status -> viewModelScope.launch { audioState(Transport.RECORDING, status) } },
        inputFactory = inputFactory,
        outputFactory = { outputFactory(true) },
    )
    private val player: PlaybackEngine = PlaybackEngine(
        session = session,
        withClicks = { clicksOnPlayback },
        onProgress = { f -> viewModelScope.launch { playhead = f } },
        onFinished = {},
        onState = { status -> viewModelScope.launch { audioState(Transport.PLAYING, status) } },
        outputFactory = { outputFactory(false) },
    )

    internal fun updateCalibration(estimateMs: Float?) {
        if (estimateMs == null) return
        autoLatencyMs = estimateMs
        prefs.edit().putFloat(AUTO_LATENCY_KEY, estimateMs).apply()
    }

    init {
        readPreferences()
        if (prefs.contains(AUTO_LATENCY_KEY)) autoLatencyMs = prefs.getFloat(AUTO_LATENCY_KEY, 0f)
        storageMessage = "Loading recording…"
        viewModelScope.launch {
            val loaded = Session()
            var loadError: String? = null
            val restored = withContext(Dispatchers.IO) {
                store.load(loaded) { loadError = "Cannot load saved recording: ${it.message}" }
            }
            restored?.let { (t, l, d, g) ->
                tempo = t
                manualOffset = l
                clickDensity = d
                measurementGrid = g
            }
            readPreferences()
            if (restored != null && (measurementGrid != restored.fourth || clickDensity != restored.third)) {
                withContext(Dispatchers.Default) { loaded.updateOnsetDeviations(measurementGrid, clickDensity) }
            }
            synchronized(session) { session.replaceWith(loaded) }
            storageMessage = loadError?.let { if (restored != null) "$it Previous recording restored." else it }
            saveSettings()
            playhead = session.length
            loading = false
            bump()
        }
    }

    private fun readPreferences() {
        // Preferences take priority over settings from a legacy recording.
        tempo = prefs.getInt("tempo", tempo).coerceIn(MIN_TEMPO, MAX_TEMPO)
        manualOffset = prefs.getInt("manual_latency_ms", manualOffset).coerceIn(-100, 300)
        clickDensity = ClickDensity.entries.firstOrNull { it.name == prefs.getString("density", clickDensity.name) } ?: clickDensity
        measurementGrid = MeasurementGrid.entries.firstOrNull { it.name == prefs.getString("grid", measurementGrid.name) } ?: measurementGrid
        playbackClicks = prefs.getBoolean("clicks_on_playback", false)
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
        if (!storageBusy && transport == Transport.STOPPED) { clickDensity = density; saveSettings() }
    }
    fun changeMeasurementGrid(grid: MeasurementGrid) {
        if (!storageBusy && transport == Transport.STOPPED) {
            measurementGrid = grid
            saveSettings()
            synchronized(session) { session.updateOnsetDeviations(grid, clickDensity) }
            bump()
        }
    }
    fun nudgeTempo(delta: Int) = changeTempo(tempo + delta)

    fun toggleRecord() = toggle(Transport.RECORDING)
    fun togglePlay() = toggle(Transport.PLAYING)

    private fun toggle(mode: Transport) {
        if (storageBusy) return
        if (activeMode == mode && transport != Transport.STOPPING) { stop(); return }
        if (activeMode != null) {
            stop()
            afterStop = { start(mode) }
        } else start(mode)
    }

    private fun start(mode: Transport) {
        if (mode == Transport.RECORDING && !hasPermission) return
        if (mode == Transport.RECORDING && session.length >= session.captureLimit) {
            audioMessage = CAPTURE_LIMIT_MESSAGE
            return
        }
        if (mode == Transport.PLAYING && session.length == 0L) return
        audioMessage = null
        activeMode = mode
        if (mode == Transport.RECORDING) {
            playhead = session.length
            recorder.start()
        } else {
            if (playhead >= session.length) playhead = 0
            player.start(playhead)
        }
    }

    private fun audioState(mode: Transport, status: RunStatus) {
        if (activeMode != mode) return
        when (status.state) {
            RunState.STARTING -> transport = Transport.STARTING
            RunState.RUNNING -> transport = mode
            RunState.STOPPING -> transport = Transport.STOPPING
            RunState.STOPPED, RunState.ERROR -> {
                activeMode = null
                transport = Transport.STOPPED
                if (status.state == RunState.ERROR) audioMessage = "Audio stopped: ${status.error}"
                if (mode == Transport.RECORDING) {
                    synchronized(session) { session.updateOnsetDeviations(measurementGrid, clickDensity) }
                    playhead = session.length
                    if (session.length >= session.captureLimit) audioMessage = CAPTURE_LIMIT_MESSAGE
                    persist()
                }
                bump()
                val next = afterStop
                afterStop = null
                next?.invoke()
            }
        }
    }

    fun stop() {
        afterStop = null
        recorder.stop()
        player.stop()
    }

    fun erase() {
        if (storageBusy) return
        stop()
        if (activeMode != null) afterStop = { eraseStopped() } else eraseStopped()
    }

    private fun eraseStopped() {
        synchronized(session) { session.clear() }
        playhead = 0
        runStorage("Erasing recording…", "Recording erased", "Cannot erase recording", store.prepareDelete())
        bump()
    }

    fun exportWav(onReady: (File) -> Unit) {
        if (storageBusy || transport != Transport.STOPPED || activeMode != null) return
        val snapshot = session.snapshot()
        exporting = true
        storageMessage = "Exporting recording…"
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { store.exportWav(snapshot) } }
            exporting = false
            storageMessage = result.fold({ "Recording exported" }, { "Cannot export recording: ${it.message}" })
            result.onSuccess { file ->
                runCatching { onReady(file) }.onFailure { storageMessage = "Cannot share recording: ${it.message}" }
            }
        }
    }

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
        const val CAPTURE_LIMIT_MESSAGE = "Recording stopped at the 10-minute limit. Erase the recording before you record again. You can play or export it first."
        const val MIN_TEMPO = 1
        const val MAX_TEMPO = 300
        private const val AUTO_LATENCY_KEY = "auto_latency_ms"
    }
}
