package com.mticon.mentorapp.lessons.data

import android.content.Context
import kotlinx.serialization.json.Json

/** Loads curriculum + lessons from assets/lessons/. Parses once, caches. */
class LessonRepository(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val lessonCache = HashMap<String, Lesson>()
    private var curriculumCache: Curriculum? = null

    fun curriculum(): Curriculum {
        curriculumCache?.let { return it }
        val text = readAsset("lessons/curriculum.json")
        return json.decodeFromString(Curriculum.serializer(), text).also { curriculumCache = it }
    }

    /** True if a content file exists for this lesson id (else show "coming soon"). */
    fun hasLesson(id: String): Boolean =
        lessonCache.containsKey(id) || runCatching {
            context.assets.open("lessons/$id.json").close()
        }.isSuccess

    fun loadLesson(id: String): Lesson {
        lessonCache[id]?.let { return it }
        val text = readAsset("lessons/$id.json")
        return json.decodeFromString(Lesson.serializer(), text).also { lessonCache[id] = it }
    }

    private fun readAsset(path: String): String =
        context.assets.open(path).bufferedReader().use { it.readText() }
}
