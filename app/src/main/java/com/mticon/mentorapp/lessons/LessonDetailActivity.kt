package com.mticon.mentorapp.lessons

import android.os.Bundle
import android.widget.Button
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.viewpager2.widget.ViewPager2
import com.mticon.mentorapp.R
import com.mticon.mentorapp.lessons.ai.AiTutorClient
import com.mticon.mentorapp.lessons.data.Lesson
import com.mticon.mentorapp.lessons.data.LessonRepository
import com.mticon.mentorapp.lessons.data.ProgressStore
import com.mticon.mentorapp.lessons.ui.LessonPagerAdapter
import com.mticon.mentorapp.lessons.ui.OnCardResolved
import com.mticon.mentorapp.utils.confirmHaptic
import com.mticon.mentorapp.utils.tapHaptic

class LessonDetailActivity : AppCompatActivity(R.layout.activity_lesson_detail), OnCardResolved {

    private val ai by lazy { AiTutorClient(this) }
    fun aiClient() = ai

    private lateinit var lesson: Lesson
    private lateinit var progress: ProgressStore
    private lateinit var pager: ViewPager2
    private lateinit var nextBtn: Button
    private lateinit var progressBar: ProgressBar
    private lateinit var pageInfo: TextView

    /** Answers given in this sitting, so the summary reflects this run only. */
    private var answeredThisRun = 0
    private var correctThisRun = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        progress = ProgressStore(this)
        val id = intent.getStringExtra(EXTRA_LESSON_ID) ?: run { finish(); return }
        lesson = LessonRepository(this).loadLesson(id)

        findViewById<TextView>(R.id.lessonTitleBar).text = lesson.title
        findViewById<ImageButton>(R.id.closeBtn).setOnClickListener { finish() }
        progressBar = findViewById(R.id.cardProgress)
        pageInfo = findViewById(R.id.cardPageInfo)
        nextBtn = findViewById(R.id.nextBtn)
        pager = findViewById(R.id.pager)

        pager.offscreenPageLimit = 1
        pager.adapter = LessonPagerAdapter(this, id, lesson.cards.size)
        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) = updateChrome(position)
        })
        nextBtn.setOnClickListener { it.tapHaptic(); onNext() }

        // Resume support. Clamped because a lesson can get shorter between
        // releases and an out-of-range index would crash the pager.
        val startCard = intent.getIntExtra(EXTRA_START_CARD, 0)
            .coerceIn(0, (lesson.cards.size - 1).coerceAtLeast(0))
        if (startCard > 0) pager.setCurrentItem(startCard, false)

        updateChrome(startCard)
    }

    /**
     * Saved on the way out rather than on every swipe: leaving mid-lesson is
     * exactly the case resume exists for, and onPause catches every route out
     * including the back gesture and the recents screen.
     */
    override fun onPause() {
        super.onPause()
        if (!progress.isComplete(lesson.id)) {
            progress.saveResume(lesson.id, pager.currentItem, lesson.title)
        }
    }

    private fun updateChrome(pos: Int) {
        val total = lesson.cards.size
        progressBar.max = total
        progressBar.setProgress(pos + 1, true)
        pageInfo.text = "${pos + 1} / $total"
        nextBtn.text = if (pos == total - 1) "Finish lesson" else "Continue"
    }

    private fun onNext() {
        val pos = pager.currentItem
        if (pos < lesson.cards.size - 1) {
            pager.setCurrentItem(pos + 1, true)
        } else {
            progress.markComplete(lesson.id, lesson.reward)
            nextBtn.confirmHaptic()
            showSummary()
        }
    }

    /**
     * End-of-lesson score.
     *
     * Only shown when the lesson actually asked something — a summary reading
     * "0 of 0 correct" after a reading-only lesson is noise. The dialog names
     * the questions still outstanding so the review is actionable rather than
     * just a number.
     */
    private fun showSummary() {
        if (answeredThisRun == 0) {
            finish()
            return
        }

        val outstanding = progress.missedInLesson(lesson.id)
        val message = buildString {
            append(getString(R.string.quiz_score, correctThisRun, answeredThisRun))
            appendLine()
            appendLine()
            if (outstanding.isEmpty()) {
                append(getString(R.string.quiz_review_empty))
            } else {
                appendLine(getString(R.string.quiz_review_title))
                outstanding.forEach { cardId ->
                    val card = lesson.cards.firstOrNull { it.id == cardId }
                    append("• ")
                    appendLine(card?.heading ?: card?.prompt ?: cardId)
                }
            }
        }

        AlertDialog.Builder(this)
            .setTitle(lesson.title)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok) { _, _ -> finish() }
            .setOnDismissListener { finish() }
            .show()
    }

    override fun onCardResolved(cardId: String, correct: Boolean) {
        answeredThisRun++
        if (correct) correctThisRun++
        progress.recordAnswer(lesson.id, cardId, correct)
    }

    companion object {
        const val EXTRA_LESSON_ID = "lesson_id"

        /** Card index to open at, used by "continue where you left off". */
        const val EXTRA_START_CARD = "start_card"
    }
}
