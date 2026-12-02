package com.mticon.mentorapp.lessons

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.mticon.mentorapp.R
import com.mticon.mentorapp.lessons.data.LessonRepository
import com.mticon.mentorapp.lessons.data.ProgressStore
import com.mticon.mentorapp.lessons.ui.CurriculumAdapter
import com.mticon.mentorapp.utils.UiFeedback
import com.mticon.mentorapp.utils.tapHaptic

class LessonsActivity : AppCompatActivity(R.layout.activity_curriculum) {

    private lateinit var repo: LessonRepository
    private lateinit var progressStore: ProgressStore
    private lateinit var adapter: CurriculumAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = LessonRepository(this)
        progressStore = ProgressStore(this)

        // Opening the course counts as showing up — otherwise a user who reads
        // without finishing a lesson loses a streak they were actually keeping.
        progressStore.recordActivity()

        val curriculum = repo.curriculum()
        findViewById<TextView>(R.id.courseTitle).text = curriculum.title
        findViewById<TextView>(R.id.courseSubtitle).text = curriculum.subtitle

        val rv = findViewById<RecyclerView>(R.id.recycler)
        rv.layoutManager = LinearLayoutManager(this)
        adapter = CurriculumAdapter(curriculum, progressStore) { lessonRef ->
            if (!repo.hasLesson(lessonRef.id)) {
                UiFeedback.info(this, "Coming soon 🔒")
            } else {
                openLesson(lessonRef.id)
            }
        }
        rv.adapter = adapter
    }

    override fun onResume() {
        super.onResume()
        adapter.refreshProgress()

        val total = repo.curriculum().modules.sumOf { it.lessons.size }
        findViewById<ProgressBar>(R.id.overallProgress).apply {
            max = total; setProgress(progressStore.completedCount(), true)
        }
        findViewById<TextView>(R.id.overallText).text =
            "${progressStore.completedCount()} of $total lessons complete"

        renderStreak()
        renderResume()
    }

    private fun renderStreak() {
        val streak = progressStore.streak()
        findViewById<TextView>(R.id.streakText).apply {
            // A "0-day streak" label is a reminder of failure; show nothing.
            visibility = if (streak > 0) View.VISIBLE else View.GONE
            if (streak > 0) text = getString(R.string.lesson_streak, streak)
        }

        findViewById<TextView>(R.id.dailyGoalText).text =
            if (progressStore.dailyGoalMet()) {
                getString(R.string.lesson_daily_goal_done)
            } else {
                getString(
                    R.string.lesson_daily_goal,
                    progressStore.todayCount(),
                    ProgressStore.DAILY_GOAL
                )
            }
    }

    private fun renderResume() {
        val resume = progressStore.resume()
        val button = findViewById<MaterialButton>(R.id.btnResume)

        // Also hidden when the saved lesson no longer exists — content can be
        // removed between releases and a button that opens nothing is worse
        // than no button.
        if (resume == null || !repo.hasLesson(resume.lessonId)) {
            button.visibility = View.GONE
            return
        }

        button.visibility = View.VISIBLE
        button.text = if (resume.title.isNotBlank()) {
            getString(R.string.lesson_resume_named, resume.title)
        } else {
            getString(R.string.lesson_resume)
        }
        button.setOnClickListener {
            it.tapHaptic()
            openLesson(resume.lessonId, resume.cardIndex)
        }
    }

    private fun openLesson(lessonId: String, startCard: Int = 0) {
        startActivity(
            Intent(this, LessonDetailActivity::class.java)
                .putExtra(LessonDetailActivity.EXTRA_LESSON_ID, lessonId)
                .putExtra(LessonDetailActivity.EXTRA_START_CARD, startCard)
        )
    }
}
