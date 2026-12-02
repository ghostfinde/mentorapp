package com.mticon.mentorapp.lessons.ui

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.mticon.mentorapp.R
import com.mticon.mentorapp.ai.AiChartScanActivity
import com.mticon.mentorapp.lessons.LessonDetailActivity
import com.mticon.mentorapp.lessons.data.ActionLink
import com.mticon.mentorapp.lessons.data.Card
import com.mticon.mentorapp.lessons.data.InteractionType
import com.mticon.mentorapp.lessons.data.KeyPoint
import com.mticon.mentorapp.lessons.data.LessonRepository
import kotlinx.coroutines.launch

interface OnCardResolved { fun onCardResolved(cardId: String, correct: Boolean) }

class LessonCardFragment : Fragment(R.layout.fragment_lesson_card) {

    private lateinit var card: Card
    private var resolved = false
    private var infographic: InfographicView? = null
    private var tradeSimView: TradeSimView? = null
    private var played = false

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val repo = LessonRepository(requireContext())
        val lessonId = requireArguments().getString(ARG_LESSON)!!
        val index = requireArguments().getInt(ARG_INDEX)
        card = repo.loadLesson(lessonId).cards[index]

        val kicker = view.findViewById<TextView>(R.id.kicker)
        val heading = view.findViewById<TextView>(R.id.heading)
        val panel = view.findViewById<View>(R.id.infographicPanel)
        infographic = view.findViewById(R.id.infographic)
        val chart = view.findViewById<ChartView>(R.id.chart)
        val keyPoints = view.findViewById<LinearLayout>(R.id.keyPoints)
        val tipBox = view.findViewById<LinearLayout>(R.id.tipBox)
        val body = view.findViewById<TextView>(R.id.body)
        val prompt = view.findViewById<TextView>(R.id.prompt)
        val choices = view.findViewById<LinearLayout>(R.id.choices)
        val revealBox = view.findViewById<LinearLayout>(R.id.revealBox)
        val verdict = view.findViewById<TextView>(R.id.verdict)
        val explanation = view.findViewById<TextView>(R.id.explanation)

        card.kicker?.let { kicker.visibility = View.VISIBLE; kicker.text = it }
        card.heading?.let { heading.visibility = View.VISIBLE; heading.text = it }

        card.infographic?.let { panel.visibility = View.VISIBLE; infographic?.setData(it) }
        card.chart?.let { chart.visibility = View.VISIBLE; chart.setChart(it) }

        val tradeSim = view.findViewById<TradeSimView>(R.id.tradeSim)
        card.tradeSim?.let { tradeSim.visibility = View.VISIBLE; tradeSim.setup(it) }
        tradeSimView = tradeSim

        buildKeyPoints(keyPoints, card.keyPoints)

        card.tip?.let {
            tipBox.visibility = View.VISIBLE
            view.findViewById<TextView>(R.id.tipText).text = it
        }
        card.body?.let { body.visibility = View.VISIBLE; body.text = it }

        buildActions(view.findViewById(R.id.actions), card.actions)

        when (card.interaction.type) {
            InteractionType.PREDICT -> setupPredict(chart, prompt, choices, revealBox, verdict, explanation)
            InteractionType.QUIZ -> setupQuiz(prompt, choices, revealBox, verdict, explanation)
            InteractionType.TAP_DRAW -> setupTapDraw(chart, prompt, choices, revealBox, verdict, explanation)
            InteractionType.NONE -> markResolved(true)
        }

        setupTutor(view)
    }

    override fun onResume() {
        super.onResume()
        if (!played) {
            played = true
            infographic?.post { infographic?.play() }
            tradeSimView?.post { tradeSimView?.play() }
        }
    }

    // ── Key points: animated rows ─────────────────────────────
    private fun buildKeyPoints(container: LinearLayout, points: List<KeyPoint>) {
        points.forEachIndexed { i, kp ->
            val row = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(R.drawable.bg_keypoint)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
                layoutParams = lp
                alpha = 0f
                translationY = dp(12).toFloat()
            }
            val icon = TextView(requireContext()).apply {
                text = kp.icon; textSize = 17f
                layoutParams = LinearLayout.LayoutParams(dp(30), LinearLayout.LayoutParams.WRAP_CONTENT)
            }
            val txt = TextView(requireContext()).apply {
                text = kp.text; textSize = 15f
                setTextColor(Color.parseColor("#1E293B"))
                setLineSpacing(0f, 1.25f)
            }
            row.addView(icon); row.addView(txt)
            container.addView(row)
            row.animate().alpha(1f).translationY(0f).setStartDelay(120L + i * 80L)
                .setDuration(320).start()
        }
    }

    // ── Action rows: broker links / open scanner ──────────────
    private fun buildActions(container: LinearLayout, actions: List<ActionLink>) {
        actions.forEachIndexed { i, a ->
            val row = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(R.drawable.bg_keypoint)
                isClickable = true; isFocusable = true
                setPadding(dp(14), dp(14), dp(14), dp(14))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
                alpha = 0f; translationY = dp(12).toFloat()
            }
            val icon = TextView(requireContext()).apply {
                text = a.icon; textSize = 20f
                layoutParams = LinearLayout.LayoutParams(dp(36), LinearLayout.LayoutParams.WRAP_CONTENT)
            }
            val texts = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            texts.addView(TextView(requireContext()).apply {
                text = a.title; textSize = 16f; setTextColor(Color.parseColor("#0F172A"))
                typeface = android.graphics.Typeface.DEFAULT_BOLD
            })
            if (a.subtitle.isNotEmpty()) texts.addView(TextView(requireContext()).apply {
                text = a.subtitle; textSize = 13f; setTextColor(Color.parseColor("#64748B"))
                setPadding(0, dp(2), 0, 0)
            })
            val chevron = ImageView(requireContext()).apply {
                setImageResource(R.drawable.ic_chevron_right)
                layoutParams = LinearLayout.LayoutParams(dp(24), dp(24))
            }
            row.addView(icon); row.addView(texts); row.addView(chevron)
            row.setOnClickListener { openAction(a) }
            container.addView(row)
            row.animate().alpha(1f).translationY(0f).setStartDelay(120L + i * 80L).setDuration(320).start()
        }
    }

    private fun openAction(a: ActionLink) {
        try {
            if (a.openScanner) {
                startActivity(Intent(requireContext(), AiChartScanActivity::class.java))
            } else if (!a.url.isNullOrEmpty()) {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(a.url)))
            }
        } catch (e: Exception) {
            Toast.makeText(requireContext(), "Couldn't open that link", Toast.LENGTH_SHORT).show()
        }
    }

    // ── PREDICT ───────────────────────────────────────────────
    private fun setupPredict(
        chart: ChartView, prompt: TextView, choices: LinearLayout,
        revealBox: LinearLayout, verdict: TextView, explanation: TextView
    ) {
        prompt.visibility = View.VISIBLE; prompt.text = card.prompt ?: "Up or down?"
        val down = btn("↓ Down", R.drawable.bg_btn_down, "#B91C1C")
        val up = btn("↑ Up", R.drawable.bg_btn_up, "#15803D")
        choices.addView(down); choices.addView(up)
        val pick = { guess: String ->
            if (!resolved) {
                kids(choices).forEach { it.isEnabled = false }
                chart.revealRemaining {
                    card.reveal?.annotations?.let { chart.addAnnotations(it, true) }
                    val ok = guess.equals(card.reveal?.correct, true)
                    showReveal(revealBox, verdict, explanation, ok)
                    markResolved(ok)
                }
            }
        }
        down.setOnClickListener { pick("down") }
        up.setOnClickListener { pick("up") }
    }

    // ── QUIZ ──────────────────────────────────────────────────
    private fun setupQuiz(
        prompt: TextView, choices: LinearLayout,
        revealBox: LinearLayout, verdict: TextView, explanation: TextView
    ) {
        prompt.visibility = View.VISIBLE; prompt.text = card.prompt ?: "Choose one:"
        choices.orientation = LinearLayout.VERTICAL
        card.interaction.choices.forEach { choice ->
            val b = btn(choice, R.drawable.bg_btn_choice, "#1E293B")
            b.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52)
            ).apply { topMargin = dp(8) }
            b.setOnClickListener {
                if (!resolved) {
                    kids(choices).forEach { it.isEnabled = false }
                    val ok = choice.equals(card.reveal?.correct, true)
                    showReveal(revealBox, verdict, explanation, ok)
                    markResolved(ok)
                }
            }
            choices.addView(b)
        }
    }

    // ── TAP_DRAW ──────────────────────────────────────────────
    private fun setupTapDraw(
        chart: ChartView, prompt: TextView, choices: LinearLayout,
        revealBox: LinearLayout, verdict: TextView, explanation: TextView
    ) {
        prompt.visibility = View.VISIBLE; prompt.text = card.prompt ?: "Tap the level, then confirm."
        chart.enableTapDraw(true)
        var price: Float? = null
        chart.onUserLine = { price = it }
        val confirm = btn("Confirm line", R.drawable.bg_btn_choice, "#1E293B")
        choices.addView(confirm)
        confirm.setOnClickListener {
            if (resolved) return@setOnClickListener
            val target = card.reveal?.target
            val ok = price != null && target != null && chart.toleranceMatches(target.price, card.reveal?.tolerance ?: 0f)
            chart.enableTapDraw(false)
            target?.let { chart.addAnnotations(listOf(it), true) }
            card.reveal?.annotations?.let { chart.addAnnotations(it, true) }
            showReveal(revealBox, verdict, explanation, ok)
            markResolved(ok)
        }
    }

    private fun showReveal(box: LinearLayout, verdict: TextView, explanation: TextView, ok: Boolean) {
        box.visibility = View.VISIBLE
        verdict.text = if (ok) "✓ Correct" else "✗ Not quite — here's why"
        verdict.setTextColor(Color.parseColor(if (ok) "#15803D" else "#B91C1C"))
        explanation.text = card.reveal?.explanation ?: ""
        box.alpha = 0f; box.animate().alpha(1f).setDuration(300).start()
    }

    // ── Tutor strip ───────────────────────────────────────────
    private fun setupTutor(view: View) {
        val toggle = view.findViewById<TextView>(R.id.tutorToggle)
        val panel = view.findViewById<LinearLayout>(R.id.tutorPanel)
        val input = view.findViewById<EditText>(R.id.askInput)
        val btn = view.findViewById<Button>(R.id.askBtn)
        val progress = view.findViewById<ProgressBar>(R.id.askProgress)
        val answer = view.findViewById<TextView>(R.id.askAnswer)
        val host = activity as? LessonDetailActivity ?: return

        toggle.setOnClickListener {
            panel.visibility = if (panel.visibility == View.GONE) View.VISIBLE else View.GONE
        }
        btn.setOnClickListener {
            val q = input.text.toString().trim()
            if (q.isEmpty()) return@setOnClickListener
            progress.visibility = View.VISIBLE; answer.visibility = View.GONE; btn.isEnabled = false
            viewLifecycleOwner.lifecycleScope.launch {
                val ctx = "Lesson card: ${card.heading ?: card.id}. ${card.reveal?.explanation ?: card.body ?: ""}"
                val reply = host.aiClient().runCatching { ask(q, ctx) }
                    .getOrDefault("Couldn't reach the tutor right now — check your connection and try again.")
                progress.visibility = View.GONE
                answer.visibility = View.VISIBLE; answer.text = reply
                btn.isEnabled = true
            }
        }
    }

    private fun btn(label: String, bg: Int, color: String): Button {
        val b = Button(requireContext())
        b.text = label; b.setBackgroundResource(bg); b.setTextColor(Color.parseColor(color))
        b.isAllCaps = false; b.textSize = 15f; b.stateListAnimator = null
        b.gravity = Gravity.CENTER
        b.layoutParams = LinearLayout.LayoutParams(0, dp(52), 1f).apply {
            marginStart = dp(5); marginEnd = dp(5)
        }
        return b
    }

    private fun markResolved(ok: Boolean) {
        if (resolved) return
        resolved = true
        (activity as? OnCardResolved)?.onCardResolved(card.id, ok)
    }

    private fun kids(l: LinearLayout) = (0 until l.childCount).map { l.getChildAt(it) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val ARG_LESSON = "lesson"
        private const val ARG_INDEX = "index"
        fun new(lessonId: String, cardIndex: Int) = LessonCardFragment().apply {
            arguments = Bundle().apply { putString(ARG_LESSON, lessonId); putInt(ARG_INDEX, cardIndex) }
        }
    }
}
