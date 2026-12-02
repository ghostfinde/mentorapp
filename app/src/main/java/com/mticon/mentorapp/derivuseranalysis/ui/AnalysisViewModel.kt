package com.mticon.mentorapp.derivuseranalysis.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mticon.mentorapp.derivuseranalysis.annotation.Annotation
import com.mticon.mentorapp.derivuseranalysis.annotation.AnnotationBuilder
import com.mticon.mentorapp.derivuseranalysis.annotation.AnnotationLayer
import com.mticon.mentorapp.derivuseranalysis.data.Candle
import com.mticon.mentorapp.derivuseranalysis.data.CandleRepository
import com.mticon.mentorapp.derivuseranalysis.data.DerivSymbol
import com.mticon.mentorapp.derivuseranalysis.data.DerivSymbols
import com.mticon.mentorapp.derivuseranalysis.data.Timeframe
import com.mticon.mentorapp.derivuseranalysis.engine.AnalysisResult
import com.mticon.mentorapp.derivuseranalysis.engine.ConfluenceResult
import com.mticon.mentorapp.derivuseranalysis.engine.ConfluenceScorer
import com.mticon.mentorapp.derivuseranalysis.engine.IndicatorSignal
import com.mticon.mentorapp.derivuseranalysis.engine.IndicatorSignalDetector
import com.mticon.mentorapp.derivuseranalysis.engine.PriceActionEngine
import com.mticon.mentorapp.derivuseranalysis.engine.TradeLevelCalculator
import com.mticon.mentorapp.derivuseranalysis.engine.TradeSetup
import com.mticon.mentorapp.derivuseranalysis.narrate.GeminiNarrator
import com.mticon.mentorapp.derivuseranalysis.narrate.Narration
import com.mticon.mentorapp.derivuseranalysis.narrate.NarrationProvider
import com.mticon.mentorapp.derivuseranalysis.narrate.TemplateNarrator
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface AnalysisUiState {

    data object Idle : AnalysisUiState

    data class Loading(val message: String) : AnalysisUiState

    data class Ready(
        val candles: List<Candle>,
        val result: AnalysisResult,
        val setup: TradeSetup?,
        val confluence: ConfluenceResult?,
        val signals: List<IndicatorSignal>,
        val annotations: List<Annotation>,
        val narration: Narration
    ) : AnalysisUiState

    data class Error(val message: String, val recoverable: Boolean = true) : AnalysisUiState

    data class Locked(val message: String) : AnalysisUiState
}

/**
 * Runs the whole pipeline and holds the screen's state.
 *
 * Order is fixed and each step depends on the last: fetch, analyse, derive
 * trade geometry, annotate, narrate. Narration is the only step that can fail
 * without failing the screen — NarrationProvider falls back to the template,
 * so a dead API key degrades the words, never the chart.
 *
 * The trade setup is derived HERE rather than in the Activity so the chart
 * annotations and the panel are guaranteed to be showing the same numbers.
 * Computing it in two places is how a TP line ends up disagreeing with the TP
 * tile after someone edits one of them.
 *
 * The entitlement check happens BEFORE the network call. Checking after would
 * spend a candle fetch on a user who is not allowed the result.
 */
class AnalysisViewModel(
    private val repository: CandleRepository,
    private val entitlements: AnalysisEntitlements,
    private val narrationProvider: NarrationProvider,
    private val annotationBuilder: AnnotationBuilder = AnnotationBuilder()
) : ViewModel() {

    private val _state = MutableStateFlow<AnalysisUiState>(AnalysisUiState.Idle)
    val state: StateFlow<AnalysisUiState> = _state.asStateFlow()

    private val _symbol = MutableStateFlow(defaultSymbol())
    val symbol: StateFlow<DerivSymbol> = _symbol.asStateFlow()

    private val _timeframe = MutableStateFlow(defaultTimeframe())
    val timeframe: StateFlow<Timeframe> = _timeframe.asStateFlow()

    private val _visibleLayers = MutableStateFlow(AnnotationLayer.entries.toSet())
    val visibleLayers: StateFlow<Set<AnnotationLayer>> = _visibleLayers.asStateFlow()

    private var runJob: Job? = null

    // ----------------------------------------------------------------------

    fun selectSymbol(symbol: DerivSymbol) {
        if (_symbol.value == symbol) return
        _symbol.value = symbol
        run()
    }

    fun selectTimeframe(timeframe: Timeframe) {
        if (_timeframe.value == timeframe) return
        _timeframe.value = timeframe
        run()
    }

    /**
     * Toggling a layer never re-runs the analysis or re-hits the network.
     * The view filters annotations at draw time, so this is a pure UI change.
     */
    fun setLayerVisible(layer: AnnotationLayer, visible: Boolean) {
        _visibleLayers.value = _visibleLayers.value.toMutableSet().apply {
            if (visible) add(layer) else remove(layer)
        }
    }

    fun refresh() = run(force = true)

    fun run(force: Boolean = false) {
        val symbol = _symbol.value
        val timeframe = _timeframe.value

        if (!entitlements.isMarketAllowed(symbol) ||
            !entitlements.isTimeframeAllowed(timeframe)
        ) {
            _state.value = AnalysisUiState.Locked(entitlements.lockedMessage)
            return
        }

        if (!entitlements.canRunAnalysis()) {
            _state.value = AnalysisUiState.Locked(entitlements.capReachedMessage)
            return
        }

        runJob?.cancel()
        runJob = viewModelScope.launch {
            _state.value = AnalysisUiState.Loading("Loading ${symbol.display}")

            val candlesResult = repository.getCandles(
                symbol = symbol,
                timeframe = timeframe,
                force = force
            )

            val candles = candlesResult.getOrElse { error ->
                _state.value = AnalysisUiState.Error(
                    message = error.message ?: "Could not load market data.",
                    recoverable = true
                )
                return@launch
            }

            _state.value = AnalysisUiState.Loading("Analysing")

            val analysis = PriceActionEngine.analyzeOrNull(candles, symbol, timeframe)
                .getOrElse { error ->
                    _state.value = AnalysisUiState.Error(
                        message = error.message ?: "Could not analyse this market.",
                        recoverable = true
                    )
                    return@launch
                }

            val setup = TradeLevelCalculator.calculate(analysis)

            // Scored from the finished analysis, not alongside it, so the
            // checklist can never reference a level the chart is not drawing.
            val confluence = ConfluenceScorer.score(candles, analysis)

            // MACD is reused from the confluence pass rather than recomputed —
            // two calculations of the same indicator is how a marker ends up
            // disagreeing with the checklist above it.
            val signals = IndicatorSignalDetector.detectAll(candles, confluence.macd)

            val annotations = annotationBuilder.build(analysis, setup, signals)

            // Draw first, explain second. The chart is the product; making the
            // user wait on a language model before seeing it is the wrong
            // trade, and on a slow connection it is the difference between a
            // fast feature and a sluggish one.
            _state.value = AnalysisUiState.Ready(
                candles = candles,
                result = analysis,
                setup = setup,
                confluence = confluence,
                signals = signals,
                annotations = annotations,
                narration = TemplateNarrator().narrate(analysis)
            )

            entitlements.recordAnalysisRun()

            if (entitlements.isAiNarrationAllowed()) {
                val narration = narrationProvider.narrate(analysis)
                val current = _state.value
                if (current is AnalysisUiState.Ready && current.result === analysis) {
                    _state.value = current.copy(narration = narration)
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        runJob?.cancel()
        repository.close()
    }

    // ----------------------------------------------------------------------

    private fun defaultSymbol(): DerivSymbol =
        entitlements.availableMarkets().firstOrNull() ?: DerivSymbols.EURUSD

    private fun defaultTimeframe(): Timeframe =
        entitlements.availableTimeframes().firstOrNull() ?: Timeframe.H4

    /**
     * Factory. Swap [UnlockedEntitlements] for the ScanManager adapter and
     * pass a real Gemini key to enable AI narration.
     */
    class Factory(
        private val entitlements: AnalysisEntitlements,
        private val context: android.content.Context? = null
    ) : ViewModelProvider.Factory {

        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(AnalysisViewModel::class.java)) {
                "Unknown ViewModel: ${modelClass.name}"
            }
            return AnalysisViewModel(
                repository = CandleRepository(),
                entitlements = entitlements,
                narrationProvider = NarrationProvider(
                    geminiNarrator = context?.let { GeminiNarrator(it) },
                    aiEnabled = { entitlements.isAiNarrationAllowed() }
                )
            ) as T
        }
    }
}