package com.mticon.mentorapp.ai

import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.mticon.mentorapp.R

/**
 * Broker landing screen for IB promotion.
 *
 * Shows broker logo, tagline, deposit bonus, quick stats (execution / withdrawal / min deposit)
 * and a bullet list of selling points. The primary CTA launches the IB link in the user's
 * default browser via Intent.ACTION_VIEW (FLAG_ACTIVITY_NEW_TASK).
 */
class BrokerDetailActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_BROKER_KEY = "broker_key"

        const val BROKER_JUSTMARKETS = "justmarkets"
        const val BROKER_EXNESS      = "exness"
        const val BROKER_DERIV       = "deriv"
        const val BROKER_HEADWAY     = "headway"
    }

    private data class BrokerInfo(
        val key: String,
        val name: String,
        val tagline: String,
        val logoRes: Int,
        val bonusText: String,
        val ibLink: String,
        val executionSpeed: String,
        val withdrawalSpeed: String,
        val minDeposit: String,
        val features: List<Pair<String, String>>,
        val accentColor: Int
    )

    private val brokers by lazy {
        mapOf(
            BROKER_JUSTMARKETS to BrokerInfo(
                key             = BROKER_JUSTMARKETS,
                name            = "JustMarkets",
                tagline         = "Lightning-fast execution. Trusted worldwide.",
                logoRes         = R.drawable.ic_broker_justmarkets,
                bonusText       = "Up to 120% Deposit Bonus",
                ibLink          = "https://one.justmarkets.link/a/bs2iz0egty",
                executionSpeed  = "<60 ms",
                withdrawalSpeed = "Same day",
                minDeposit      = "\$10",
                accentColor     = 0xFF2E5BFF.toInt(),
                features = listOf(
                    "⚡" to "Order execution under 60 ms — perfect for scalpers and AI signals",
                    "💸" to "Same-day withdrawals via card, bank transfer & crypto",
                    "🛡️" to "Regulated by FSA and CySEC — your funds stay safe",
                    "📉" to "Raw spreads from 0.0 pips on Pro accounts",
                    "💵" to "Minimum deposit just \$10 — start small, grow big",
                    "🎁" to "Welcome bonus up to 120% on your first deposit"
                )
            ),
            BROKER_EXNESS to BrokerInfo(
                key             = BROKER_EXNESS,
                name            = "Exness",
                tagline         = "Instant withdrawals. Pro-grade execution.",
                logoRes         = R.drawable.ic_broker_exness,
                bonusText       = "Exclusive Exness Rewards",
                ibLink          = "https://one.exnesstrack.net/a/h94sw3cov1",
                executionSpeed  = "<50 ms",
                withdrawalSpeed = "Instant",
                minDeposit      = "\$1",
                accentColor     = 0xFFFFD600.toInt(),
                features = listOf(
                    "⚡" to "Sub-50 ms execution speed on MT4 and MT5",
                    "💸" to "Instant automatic withdrawals — 24/7, no waiting",
                    "🛡️" to "Regulated by FCA, CySEC, FSA & more — bank-grade security",
                    "📉" to "Tight spreads from 0.0 pips on Raw Spread accounts",
                    "💵" to "Standard Cent account — start with as little as \$1",
                    "🌍" to "Multi-currency wallet, no swap accounts available"
                )
            ),
            BROKER_HEADWAY to BrokerInfo(
                key             = BROKER_HEADWAY,
                name            = "Headway",
                tagline         = "Start with no deposit. Withdraw fast.",
                logoRes         = R.drawable.ic_broker_headway,
                bonusText       = "No-Deposit Welcome Bonus",
                ibLink          = "https://headway.partners/user/signup?hwp=e94bbe",
                executionSpeed  = "<70 ms",
                withdrawalSpeed = "Minutes",
                minDeposit      = "\$1",
                accentColor     = 0xFF00E5FF.toInt(),
                features = listOf(
                    "🎁" to "No-deposit welcome bonus — try live trading before funding",
                    "💸" to "Withdrawals processed in minutes, no commission",
                    "⚡" to "MT4 and MT5 with fast execution for AI signals",
                    "📉" to "Zero-spread accounts available on major pairs",
                    "💵" to "Start from \$1 — no barrier to getting going",
                    "🌍" to "Local payment methods across Africa, Asia and LATAM"
                )
            ),
                        BROKER_DERIV to BrokerInfo(
                key             = BROKER_DERIV,
                name            = "Deriv",
                tagline         = "Trade 24/7 — synthetic indices, forex & more.",
                logoRes         = R.drawable.ic_broker_deriv,
                bonusText       = "Free Account — Trade in Minutes",
                ibLink          = "https://track.deriv.com/_fG7P2T8cE6LUC5-fI8wshmNd7ZgqdRLk/1/",
                executionSpeed  = "MT5-grade",
                withdrawalSpeed = "<24 hours",
                minDeposit      = "\$5",
                accentColor     = 0xFFFF3D6B.toInt(),
                features = listOf(
                    "⚡" to "MT5 execution with exclusive synthetic indices",
                    "💸" to "Withdrawals processed within 24 hours, multiple methods",
                    "🛡️" to "Regulated by MFSA, LFSA, VFSC and BVI FSC",
                    "📈" to "Trade 24/7 on synthetic markets — even on weekends",
                    "💵" to "Minimum deposit just \$5 — perfect for learners",
                    "🎯" to "Trade forex, stocks, commodities & crypto from one account"
                )
            )
        )
    }

    // ─── Views ────────────────────────────────────────────────────────────
    private lateinit var btnBack: View
    private lateinit var ivBrokerLogo: ImageView
    private lateinit var tvBrokerName: TextView
    private lateinit var tvBrokerTagline: TextView
    private lateinit var tvBonusBanner: TextView
    private lateinit var tvExecutionValue: TextView
    private lateinit var tvWithdrawalValue: TextView
    private lateinit var tvMinDepositValue: TextView
    private lateinit var layoutFeatures: LinearLayout
    private lateinit var btnOpenAccount: LinearLayout
    private lateinit var tvOpenAccountLabel: TextView
    private lateinit var bottomBar: LinearLayout

    private var currentBroker: BrokerInfo? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_broker_detail)

        bindViews()
        applyBottomBarInsets()

        val key = intent.getStringExtra(EXTRA_BROKER_KEY)
        val broker = brokers[key]
        if (broker == null) {
            Toast.makeText(this, "Broker not found", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        currentBroker = broker

        render(broker)

        btnBack.setOnClickListener { finish() }
        btnOpenAccount.setOnClickListener { openIbLink() }
    }

    private fun bindViews() {
        btnBack            = findViewById(R.id.btnBack)
        ivBrokerLogo       = findViewById(R.id.ivBrokerLogo)
        tvBrokerName       = findViewById(R.id.tvBrokerName)
        tvBrokerTagline    = findViewById(R.id.tvBrokerTagline)
        tvBonusBanner      = findViewById(R.id.tvBonusBanner)
        tvExecutionValue   = findViewById(R.id.tvExecutionValue)
        tvWithdrawalValue  = findViewById(R.id.tvWithdrawalValue)
        tvMinDepositValue  = findViewById(R.id.tvMinDepositValue)
        layoutFeatures     = findViewById(R.id.layoutFeatures)
        btnOpenAccount     = findViewById(R.id.btnOpenAccount)
        tvOpenAccountLabel = findViewById(R.id.tvOpenAccountLabel)
        bottomBar          = findViewById(R.id.bottomBar)
    }

    private fun applyBottomBarInsets() {
        val basePadL = bottomBar.paddingLeft
        val basePadT = bottomBar.paddingTop
        val basePadR = bottomBar.paddingRight
        val basePadB = bottomBar.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(bottomBar) { v, insets ->
            val sysBars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            v.setPadding(basePadL, basePadT, basePadR, basePadB + sysBars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(bottomBar)
    }

    private fun render(broker: BrokerInfo) {
        ivBrokerLogo.setImageResource(broker.logoRes)
        tvBrokerName.text       = broker.name
        tvBrokerTagline.text    = broker.tagline
        tvBonusBanner.text      = "🎁  ${broker.bonusText}"
        tvExecutionValue.text   = broker.executionSpeed
        tvWithdrawalValue.text  = broker.withdrawalSpeed
        tvMinDepositValue.text  = broker.minDeposit
        tvOpenAccountLabel.text = "Open ${broker.name} Account  →"

        layoutFeatures.removeAllViews()
        broker.features.forEach { (icon, text) ->
            layoutFeatures.addView(buildFeatureRow(icon, text))
        }
    }

    private fun buildFeatureRow(icon: String, text: String): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity     = Gravity.CENTER_VERTICAL
            background  = getDrawable(R.drawable.bg_ai_card)
            setPadding(dp(14), dp(14), dp(14), dp(14))
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).also { it.bottomMargin = dp(8) }
            layoutParams = lp
        }
        val tvIcon = TextView(this).apply {
            this.text = icon
            textSize  = 20f
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).also { it.marginEnd = dp(14) }
            layoutParams = lp
        }
        val tvText = TextView(this).apply {
            this.text = text
            textSize  = 13f
            setTextColor(0xFFDDDDDD.toInt())
            setLineSpacing(2f, 1f)
        }
        row.addView(tvIcon)
        row.addView(tvText)
        return row
    }

    /** Open IB link in the user's external browser. */
    private fun openIbLink() {
        val broker = currentBroker ?: return
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(com.mticon.mentorapp.tenant.TenantBrokers.url(this, broker.name, broker.ibLink) ?: broker.ibLink)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Could not open browser. Please install a browser and try again.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}