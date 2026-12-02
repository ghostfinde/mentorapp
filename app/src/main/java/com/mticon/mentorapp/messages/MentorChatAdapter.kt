package com.mticon.mentorapp.messages

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.cardview.widget.CardView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.mticon.mentorapp.R
import com.mticon.mentorapp.models.MentorMessage
import com.mticon.mentorapp.utils.ThemeHelper
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** One row in the mentor chat. */
sealed class ChatItem {
    abstract val key: String

    data class DayHeader(val label: String, val dayKey: String) : ChatItem() {
        override val key get() = "day:$dayKey"
    }

    data class UnreadDivider(val count: Int) : ChatItem() {
        override val key get() = "unread"
    }

    data class Message(val message: MentorMessage, val showSender: Boolean, val expanded: Boolean) : ChatItem() {
        override val key get() = "msg:${message.id}"
    }
}

class MentorChatAdapter(
    private val onMessageClick: (MentorMessage) -> Unit,
    private val onMessageLongClick: (MentorMessage) -> Unit,
    private val onAttachmentClick: (MentorMessage) -> Unit,
    private val onToggleExpand: (MentorMessage) -> Unit
) : ListAdapter<ChatItem, RecyclerView.ViewHolder>(DIFF) {

    fun messageAt(position: Int): MentorMessage? =
        (currentList.getOrNull(position) as? ChatItem.Message)?.message

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is ChatItem.DayHeader -> TYPE_DAY
        is ChatItem.UnreadDivider -> TYPE_UNREAD
        is ChatItem.Message -> TYPE_MESSAGE
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val ctx = parent.context
        return when (viewType) {
            TYPE_MESSAGE -> MessageVH(LayoutInflater.from(ctx).inflate(R.layout.item_mentor_message, parent, false))
            else -> LabelVH(TextView(ctx).apply {
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                gravity = Gravity.CENTER
                textSize = 11f
                val p = (10 * ctx.resources.displayMetrics.density).toInt()
                setPadding(p, p, p, p)
            })
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is ChatItem.DayHeader -> (holder as LabelVH).bind(item.label, false)
            is ChatItem.UnreadDivider -> (holder as LabelVH).bind(
                holder.itemView.resources.getQuantityString(R.plurals.chat_unread_divider, item.count, item.count), true
            )
            is ChatItem.Message -> (holder as MessageVH).bind(item)
        }
    }

    private class LabelVH(val tv: TextView) : RecyclerView.ViewHolder(tv) {
        fun bind(text: String, accent: Boolean) {
            val c = ThemeHelper.colors(tv.context)
            tv.text = text.uppercase()
            tv.letterSpacing = 0.08f
            tv.setTextColor(if (accent) c.primary else c.textSecondary)
        }
    }

    private inner class MessageVH(view: View) : RecyclerView.ViewHolder(view) {
        private val card = view.findViewById<CardView>(R.id.message_card)
        private val unreadDot = view.findViewById<View>(R.id.unread_indicator)
        private val priorityIcon = view.findViewById<View>(R.id.priority_icon)
        private val name = view.findViewById<TextView>(R.id.tv_mentor_name)
        private val time = view.findViewById<TextView>(R.id.tv_timestamp)
        private val subject = view.findViewById<TextView>(R.id.tv_subject)
        private val preview = view.findViewById<TextView>(R.id.tv_message_preview)
        private val attachment = view.findViewById<View>(R.id.attachment_layout)
        private val actions = view.findViewById<View>(R.id.action_buttons)

        fun bind(item: ChatItem.Message) {
            val m = item.message
            val c = ThemeHelper.colors(itemView.context)
            card?.setCardBackgroundColor(c.cardBackground)
            name?.apply {
                text = m.mentorName
                visibility = if (item.showSender) View.VISIBLE else View.GONE
                setTextColor(c.primary)
            }
            time?.text = timeLabel(m)
            subject?.apply {
                text = m.subject
                visibility = if (m.subject.isBlank()) View.GONE else View.VISIBLE
                setTextColor(c.textPrimary)
            }
            preview?.apply {
                text = m.message
                maxLines = if (item.expanded) Int.MAX_VALUE else 6
                setTextColor(c.textSecondary)
            }
            unreadDot?.apply {
                visibility = if (m.isRead) View.INVISIBLE else View.VISIBLE
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(c.primary) }
            }
            val important = m.priority.equals("high", true) || m.priority.equals("urgent", true)
            priorityIcon?.visibility = if (important) View.VISIBLE else View.GONE
            if (m.priority.equals("urgent", true)) card?.setCardBackgroundColor(Color.parseColor("#3A1420"))
            attachment?.visibility = if (m.attachmentUrl != null) View.VISIBLE else View.GONE
            attachment?.setOnClickListener { onAttachmentClick(m) }
            actions?.visibility = View.GONE

            itemView.setOnClickListener {
                if ((preview?.lineCount ?: 0) > 6 || item.expanded) onToggleExpand(m) else onMessageClick(m)
            }
            itemView.setOnLongClickListener { onMessageLongClick(m); true }
        }
    }

    companion object {
        private const val TYPE_DAY = 0
        private const val TYPE_UNREAD = 1
        private const val TYPE_MESSAGE = 2

        private val DIFF = object : DiffUtil.ItemCallback<ChatItem>() {
            override fun areItemsTheSame(a: ChatItem, b: ChatItem) = a.key == b.key
            override fun areContentsTheSame(a: ChatItem, b: ChatItem) = a == b
        }

        private val serverFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
        private val dayFormat = SimpleDateFormat("EEE d MMM yyyy", Locale.getDefault())
        private val keyFormat = SimpleDateFormat("yyyyMMdd", Locale.US)

        fun parseTimestamp(raw: String?): Date? = try {
            if (raw.isNullOrBlank()) null else synchronized(serverFormat) { serverFormat.parse(raw) }
        } catch (e: Exception) {
            null
        }

        fun dayKeyOf(date: Date): String = synchronized(keyFormat) { keyFormat.format(date) }

        fun dayLabelOf(date: Date): String {
            val today = Calendar.getInstance()
            val then = Calendar.getInstance().apply { time = date }
            val sameYear = today.get(Calendar.YEAR) == then.get(Calendar.YEAR)
            val dayDiff = today.get(Calendar.DAY_OF_YEAR) - then.get(Calendar.DAY_OF_YEAR)
            return when {
                sameYear && dayDiff == 0 -> "Today"
                sameYear && dayDiff == 1 -> "Yesterday"
                else -> synchronized(dayFormat) { dayFormat.format(date) }
            }
        }

        private fun timeLabel(m: MentorMessage): String {
            val ms = m.sentAtMillis() ?: return m.timestamp
            return synchronized(timeFormat) { timeFormat.format(Date(ms)) }
        }
    }
}
