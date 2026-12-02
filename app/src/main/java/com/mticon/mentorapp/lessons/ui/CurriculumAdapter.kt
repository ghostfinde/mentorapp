package com.mticon.mentorapp.lessons.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.mticon.mentorapp.R
import com.mticon.mentorapp.lessons.data.Curriculum
import com.mticon.mentorapp.lessons.data.LessonRef
import com.mticon.mentorapp.lessons.data.Module
import com.mticon.mentorapp.lessons.data.ProgressStore

class CurriculumAdapter(
    private val curriculum: Curriculum,
    private val progress: ProgressStore,
    private val onLesson: (LessonRef) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private sealed class Row {
        data class Header(val module: Module) : Row()
        data class LessonItem(val ref: LessonRef) : Row()
    }

    private val expanded = HashSet<Int>().apply { add(1) } // Module 1 open by default
    private val rows = ArrayList<Row>()

    init { rebuild() }

    private fun rebuild() {
        rows.clear()
        for (m in curriculum.modules) {
            rows.add(Row.Header(m))
            if (expanded.contains(m.number)) m.lessons.forEach { rows.add(Row.LessonItem(it)) }
        }
    }

    fun refreshProgress() { notifyDataSetChanged() }

    override fun getItemViewType(position: Int) =
        if (rows[position] is Row.Header) TYPE_HEADER else TYPE_LESSON

    override fun getItemCount() = rows.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inf = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER)
            HeaderVH(inf.inflate(R.layout.item_module_header, parent, false))
        else LessonVH(inf.inflate(R.layout.item_lesson_row, parent, false))
    }

    override fun onBindViewHolder(h: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is Row.Header -> (h as HeaderVH).bind(row.module)
            is Row.LessonItem -> (h as LessonVH).bind(row.ref)
        }
    }

    inner class HeaderVH(v: View) : RecyclerView.ViewHolder(v) {
        private val title: TextView = v.findViewById(R.id.moduleTitle)
        private val sub: TextView = v.findViewById(R.id.moduleSub)
        private val count: TextView = v.findViewById(R.id.moduleCount)
        private val chevron: ImageView = v.findViewById(R.id.chevron)
        fun bind(m: Module) {
            title.text = "Module ${m.number}: ${m.title}"
            sub.text = m.subtitle
            val done = m.lessons.count { progress.isComplete(it.id) }
            count.text = "$done/${m.lessons.size}"
            chevron.rotation = if (expanded.contains(m.number)) 90f else 0f
            itemView.setOnClickListener {
                if (expanded.contains(m.number)) expanded.remove(m.number) else expanded.add(m.number)
                rebuild(); notifyDataSetChanged()
            }
        }
    }

    inner class LessonVH(v: View) : RecyclerView.ViewHolder(v) {
        private val num: TextView = v.findViewById(R.id.lessonNum)
        private val title: TextView = v.findViewById(R.id.lessonTitle)
        private val reward: TextView = v.findViewById(R.id.lessonReward)
        private val check: ImageView = v.findViewById(R.id.lessonCheck)
        fun bind(ref: LessonRef) {
            num.text = ref.number.toString()
            title.text = ref.title
            reward.text = "+$${ref.reward}"
            val done = progress.isComplete(ref.id)
            check.visibility = if (done) View.VISIBLE else View.GONE
            num.setBackgroundResource(if (done) R.drawable.bg_num_done else R.drawable.bg_num)
            itemView.setOnClickListener { onLesson(ref) }
        }
    }

    companion object { private const val TYPE_HEADER = 0; private const val TYPE_LESSON = 1 }
}
