package com.mticon.mentorapp.lessons.data

import kotlinx.serialization.Serializable

// ─────────────────────────────────────────────────────────────
// CURRICULUM (landing page)  — assets/lessons/curriculum.json
// ─────────────────────────────────────────────────────────────
@Serializable
data class Curriculum(
    val title: String,
    val subtitle: String = "",
    val modules: List<Module>
)

@Serializable
data class Module(
    val number: Int,
    val title: String,
    val subtitle: String = "",
    val lessons: List<LessonRef>
)

@Serializable
data class LessonRef(
    val id: String,
    val number: Int,
    val title: String,
    val reward: Int = 100
)

// ─────────────────────────────────────────────────────────────
// LESSON CONTENT  — assets/lessons/<id>.json
// ─────────────────────────────────────────────────────────────
@Serializable
data class Lesson(
    val id: String,
    val title: String,
    val moduleNumber: Int = 0,
    val reward: Int = 100,
    val cards: List<Card>
)

@Serializable
data class Card(
    val id: String,
    val kicker: String? = null,              // small label, e.g. "MODULE 1 · LESSON 1"
    val heading: String? = null,             // big title
    val infographic: Infographic? = null,    // the hero animated visual
    val keyPoints: List<KeyPoint> = emptyList(), // animated bullet rows (icon + text)
    val body: String? = null,                // optional supporting prose (styled)
    val tip: String? = null,                 // friendly highlighted tip box
    val prompt: String? = null,              // question (PREDICT/QUIZ)
    val chart: Chart? = null,                // candlestick chart (technical lessons)
    val tradeSim: TradeSim? = null,          // interactive live-trade simulator
    val actions: List<ActionLink> = emptyList(), // tappable rows: open URL or in-app scanner
    val interaction: Interaction = Interaction(),
    val reveal: Reveal? = null
)

@Serializable
data class ActionLink(
    val icon: String = "🔗",
    val title: String,
    val subtitle: String = "",
    val url: String? = null,          // opens externally
    val openScanner: Boolean = false  // opens the in-app AI Chart Scanner
)

@Serializable
data class KeyPoint(val icon: String = "•", val text: String)

// ─────────────────────────────────────────────────────────────
// TRADE SIMULATOR — rendered by TradeSimView.
//   GUIDED: walks through spread → entry → take profit → stop loss
//           via `steps` captions (one bubble per step).
//   FREE:   learner taps Buy/Sell and watches TP/SL resolve.
// Prices are illustrative (e.g. EUR/USD around 1.16).
// ─────────────────────────────────────────────────────────────
@Serializable
data class TradeSim(
    val mode: TradeSimMode = TradeSimMode.GUIDED,
    val direction: String = "buy",        // guided demo direction: "buy" or "sell"
    val symbol: String = "EUR/USD",
    val entry: Float = 1.16100f,
    val takeProfit: Float = 1.16180f,
    val stopLoss: Float = 1.16040f,
    val steps: List<String> = emptyList() // coach-mark captions (GUIDED)
)

@Serializable
enum class TradeSimMode { GUIDED, FREE }

// ─────────────────────────────────────────────────────────────
// INFOGRAPHIC — rendered by InfographicView. Generic slots keep
// the JSON schema stable across all 40 lessons:
//   labels/values = list data;  a/b/c = type-specific text.
// See ARCHITECTURE_CONTRACT.md for what each type reads.
// ─────────────────────────────────────────────────────────────
@Serializable
data class Infographic(
    val type: InfographicType,
    val title: String? = null,
    val labels: List<String> = emptyList(),
    val values: List<Float> = emptyList(),
    val a: String? = null,
    val b: String? = null,
    val c: String? = null
)

@Serializable
enum class InfographicType {
    MARKET_TYPES,     // labels = asset classes (emoji auto-mapped)
    INVEST_VS_TRADE,  // a/b = column titles; labels = "left|right" rows
    COMPARISON,       // same as INVEST_VS_TRADE (generic)
    CURRENCY_PAIR,    // a = base ccy, b = quote ccy
    PIP_RULER,        // values = [startPrice, endPrice]; c = caption
    BAR_FILL,         // values[0] = percent 0..100; a = caption
    STACK_BARS,       // labels + values = simple bar chart
    CANDLE_ANATOMY,   // labeled single candle (open/high/low/close)
    PATTERN_ROW,      // labels = candle pattern names (auto-drawn glyphs)
    MARKET_STRUCTURE, // a = "up"/"down"; zigzag with HH/HL or LH/LL labels
    METER             // values[0] = 0..100 gauge (e.g. RSI) with oversold/overbought zones
}

// ─────────────────────────────────────────────────────────────
// CHART (technical lessons) — unchanged shared model
// ─────────────────────────────────────────────────────────────
@Serializable
data class Chart(
    val symbol: String,
    val timeframe: String,
    val candles: List<Candle>,
    val annotations: List<Annotation> = emptyList(),
    val hiddenFromIndex: Int = -1
)

@Serializable
data class Candle(val o: Float, val h: Float, val l: Float, val c: Float)

@Serializable
data class Interaction(
    val type: InteractionType = InteractionType.NONE,
    val choices: List<String> = emptyList()
)

@Serializable
enum class InteractionType { NONE, PREDICT, TAP_DRAW, QUIZ }

@Serializable
data class Reveal(
    val correct: String? = null,
    val target: Annotation? = null,
    val tolerance: Float = 0f,
    val annotations: List<Annotation> = emptyList(),
    val explanation: String = ""
)

@Serializable
data class Annotation(
    val type: AnnotationType,
    val label: String? = null,
    val color: String = "#F59E0B",
    val animate: Boolean = true,
    val price: Float = 0f,
    val i1: Int = -1, val p1: Float = 0f,
    val i2: Int = -1, val p2: Float = 0f,
    val priceTop: Float = 0f, val priceBottom: Float = 0f
)

@Serializable
enum class AnnotationType { HLINE, TRENDLINE, ARROW, LABEL, ZONE }
