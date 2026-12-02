package com.mticon.mentorapp.lessons.data

import android.content.Context
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Local lesson progress: completed lessons, quiz answers, resume point,
 * daily goal and learning streak.
 */
class ProgressStore(context: Context) {

    data class Resume(val lessonId: String, val cardIndex: Int, val title: String)

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    private fun today(): String = dayFmt.format(Date())

    // ─── Completion ─────────────────────────────────────────────────────────

    private fun completed(): Set<String> = prefs.getStringSet(KEY_COMPLETED, emptySet()) ?: emptySet()

    fun isComplete(lessonId: String): Boolean = completed().contains(lessonId)

    fun completedCount(): Int = completed().size

    fun totalXp(): Int = prefs.getInt(KEY_XP, 0)

    fun markComplete(lessonId: String, reward: Int) {
        val wasDone = isComplete(lessonId)
        val edit = prefs.edit().putStringSet(KEY_COMPLETED, completed() + lessonId)
        if (!wasDone) {
            edit.putInt(KEY_XP, totalXp() + reward)
            // Today's count only grows for lessons finished for the first time.
            val countKey = KEY_DAY_COUNT_PREFIX + today()
            edit.putInt(countKey, prefs.getInt(countKey, 0) + 1)
        }
        // A finished lesson is no longer something to resume.
        if (prefs.getString(KEY_RESUME_ID, null) == lessonId) {
            edit.remove(KEY_RESUME_ID).remove(KEY_RESUME_CARD).remove(KEY_RESUME_TITLE)
        }
        edit.apply()
        recordActivity()
    }

    // ─── Resume ─────────────────────────────────────────────────────────────

    fun saveResume(lessonId: String, cardIndex: Int, title: String) {
        prefs.edit()
            .putString(KEY_RESUME_ID, lessonId)
            .putInt(KEY_RESUME_CARD, cardIndex)
            .putString(KEY_RESUME_TITLE, title)
            .apply()
    }

    fun resume(): Resume? {
        val id = prefs.getString(KEY_RESUME_ID, null) ?: return null
        if (isComplete(id)) return null
        return Resume(id, prefs.getInt(KEY_RESUME_CARD, 0), prefs.getString(KEY_RESUME_TITLE, "") ?: "")
    }

    // ─── Quiz answers ───────────────────────────────────────────────────────

    private fun answers(lessonId: String): JSONObject =
        runCatching { JSONObject(prefs.getString(KEY_ANSWERS_PREFIX + lessonId, "{}") ?: "{}") }.getOrDefault(JSONObject())

    /** Latest answer per card wins, so a corrected miss leaves the review list. */
    fun recordAnswer(lessonId: String, cardId: String, correct: Boolean) {
        val a = answers(lessonId).put(cardId, correct)
        prefs.edit().putString(KEY_ANSWERS_PREFIX + lessonId, a.toString()).apply()
    }

    fun missedInLesson(lessonId: String): List<String> {
        val a = answers(lessonId)
        return a.keys().asSequence().filter { !a.optBoolean(it, true) }.toList()
    }

    // ─── Streak & daily goal ────────────────────────────────────────────────

    /** Marks today as a learning day. */
    fun recordActivity() {
        val days = (prefs.getStringSet(KEY_ACTIVE_DAYS, emptySet()) ?: emptySet()).toMutableSet()
        if (days.add(today())) {
            // Keep the set small: only the last ~400 days matter for a streak.
            val trimmed = days.sortedDescending().take(400).toSet()
            prefs.edit().putStringSet(KEY_ACTIVE_DAYS, trimmed).apply()
        }
    }

    /** Consecutive active days ending today (or yesterday, so the streak survives until midnight). */
    fun streak(): Int {
        val days = prefs.getStringSet(KEY_ACTIVE_DAYS, emptySet()) ?: return 0
        if (days.isEmpty()) return 0
        val cal = Calendar.getInstance()
        if (!days.contains(dayFmt.format(cal.time))) {
            cal.add(Calendar.DAY_OF_YEAR, -1)
            if (!days.contains(dayFmt.format(cal.time))) return 0
        }
        var count = 0
        while (days.contains(dayFmt.format(cal.time))) {
            count++
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }
        return count
    }

    fun todayCount(): Int = prefs.getInt(KEY_DAY_COUNT_PREFIX + today(), 0)

    fun dailyGoalMet(): Boolean = todayCount() >= DAILY_GOAL

    fun reset() {
        prefs.edit().clear().apply()
    }

    companion object {
        const val DAILY_GOAL = 2

        private const val PREFS = "mentorapp_lesson_progress"
        private const val KEY_COMPLETED = "completed"
        private const val KEY_XP = "xp"
        private const val KEY_RESUME_ID = "resume_id"
        private const val KEY_RESUME_CARD = "resume_card"
        private const val KEY_RESUME_TITLE = "resume_title"
        private const val KEY_ANSWERS_PREFIX = "answers_"
        private const val KEY_ACTIVE_DAYS = "active_days"
        private const val KEY_DAY_COUNT_PREFIX = "day_count_"
    }
}
