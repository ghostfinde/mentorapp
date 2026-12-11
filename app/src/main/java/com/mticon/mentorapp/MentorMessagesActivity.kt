package com.mticon.mentorapp

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.mticon.mentorapp.messages.ChatItem
import com.mticon.mentorapp.messages.MessageCache
import com.mticon.mentorapp.messages.MessagesApi
import com.mticon.mentorapp.messages.MentorChatAdapter
import com.mticon.mentorapp.messages.MessageNotifier
import com.mticon.mentorapp.models.MentorMessage
import com.mticon.mentorapp.utils.UiFeedback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.ItemTouchHelper
import android.util.Log
import com.mticon.mentorapp.utils.LicenseValidator
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import android.view.ViewGroup
import androidx.core.view.updatePadding
import com.mticon.mentorapp.utils.BackgroundDelivery

/**
 * Mentor messages, presented as a conversation.
 *
 * The mentor broadcasts and the trader reads, so this is a one-sided chat —
 * closer to a WhatsApp channel than a two-way thread. Everything that makes a
 * chat feel like a chat is here deliberately: newest at the bottom, day
 * separators, an unread marker you land on, and messages that mark themselves
 * read once they have actually been on screen.
 *
 * Read state is driven by visibility rather than by opening a detail screen.
 * The previous version only marked a message read when the user tapped through
 * to read it in full, so anyone who read a short message from the list still
 * carried an unread badge for it.
 */
class MentorMessagesActivity : AppCompatActivity() {

    private lateinit var recycler: RecyclerView
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var emptyState: LinearLayout
    private lateinit var progressBar: ProgressBar
    private lateinit var tvMentorName: TextView
    private lateinit var tvSubtitle: TextView
    private lateinit var filterChips: ChipGroup
    private lateinit var chipUnread: Chip
    private lateinit var chipImportant: Chip
    private lateinit var fabScrollBottom: FloatingActionButton

    private lateinit var adapter: MentorChatAdapter
    private lateinit var layoutManager: LinearLayoutManager

    private var allMessages = listOf<MentorMessage>()
    private var licenseKey: String = ""
    private var mentorName: String = "Your Mentor"

    /** Ids the user has expanded, kept across refreshes so a reload does not re-collapse. */
    private val expandedIds = mutableSetOf<Int>()

    /** Ids already sent to the server as read, so scrolling does not re-POST them. */
    private val markedRead = mutableSetOf<Int>()

    /**
     * When the conversation actually became visible.
     *
     * Marking read is held back briefly after that. Without the delay, anything
     * that puts this screen up for an instant — a notification tap that bounces
     * straight back, a rotation, an automated pass — silently clears the unread
     * state for every message on screen. That is how an urgent broadcast can be
     * read-and-forgotten 25 seconds after it was sent, with the user never
     * having seen it.
     */
    private var visibleSince: Long = 0L

    /**
     * Unread count captured when the screen opened.
     *
     * Frozen on purpose: the divider must stay where the user started reading
     * even as messages mark themselves read underneath it. Recomputing it live
     * would make the marker jump around and then vanish mid-scroll.
     */
    private var initialUnreadIds: Set<Int> = emptySet()
    private var dividerPlaced = false

    /** Set when launched from a single-message notification; consumed once. */
    private var pendingOpenMessageId: Int = 0

    private val scope = CoroutineScope(Dispatchers.Main + Job())

    private companion object {
        const val REQ_POST_NOTIFICATIONS = 7332

        /** How long a message must be on screen before it counts as read. */
        const val READ_DWELL_MILLIS = 1200L
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_mentor_messages)

        licenseKey = (intent.getStringExtra("LICENSE_KEY")
            ?: LicenseValidator(this).getActiveLicenseKey()
            ?: "").trim()
        mentorName = intent.getStringExtra("MENTOR_NAME") ?: "Your Mentor"
        pendingOpenMessageId = intent.getIntExtra(MessageNotifier.EXTRA_OPEN_MESSAGE_ID, 0)

        // Bracketed so trailing whitespace in a pasted licence key is visible.
        Log.d("ITB", "MentorMessages licence key=[$licenseKey]")

        initViews()
        setupRecycler()
        setupListeners()
        applyWindowInsets()

        // Opening the conversation clears the notification: the user is looking
        // at exactly what it was pointing them to.
        MessageNotifier.clear(this)

        // Existing users activated their licence long before the permission
        // prompt existed, so activation is not the only place to ask. Opening
        // the inbox is the other moment where wanting message alerts is obvious.
        requestNotificationPermissionIfNeeded()
        maybePromptBackgroundDelivery()

        loadMessages(firstLoad = true)
    }

    private fun initViews() {
        recycler = findViewById(R.id.recycler_messages)
        swipeRefresh = findViewById(R.id.swipe_refresh)
        emptyState = findViewById(R.id.empty_state)
        progressBar = findViewById(R.id.progress_bar)
        tvMentorName = findViewById(R.id.tv_mentor_name)
        tvSubtitle = findViewById(R.id.tv_mentor_subtitle)
        filterChips = findViewById(R.id.filter_chips)
        chipUnread = findViewById(R.id.chip_unread)
        chipImportant = findViewById(R.id.chip_important)
        fabScrollBottom = findViewById(R.id.fab_scroll_bottom)

        tvMentorName.text = mentorName
        findViewById<View>(R.id.btn_private_chat).setOnClickListener {
            startActivity(com.mticon.mentorapp.messages.StudentChatActivity.intent(this))
        }
    }

    /**
     * Nudges the user once if the OS is throttling background work.
     *
     * Shown here rather than at startup because this is the screen where late
     * messages are actually noticed, and only once — a persistent bar about a
     * setting the user has already declined is nagging, not helping.
     */
    private fun maybePromptBackgroundDelivery() {
        if (!MessageNotifier.isEnabled(this)) return
        if (!BackgroundDelivery.shouldPrompt(this)) return
        if (!BackgroundDelivery.isAggressiveOem()) return

        recycler.post {
            UiFeedback.persistent(
                this,
                getString(R.string.background_prompt),
                getString(R.string.background_fix)
            ) {
                BackgroundDelivery.markPrompted(this)
                if (!BackgroundDelivery.openSettings(this)) {
                    UiFeedback.error(this, getString(R.string.background_no_screen))
                }
            }
        }
    }

    /**
     * Asks for POST_NOTIFICATIONS once, on Android 13+.
     *
     * Existing users activated their licence long before this prompt existed,
     * so activation is not the only place to ask — opening the inbox is the
     * other moment where wanting message alerts is obvious. Denial is not fatal
     * and nothing re-prompts.
     */
    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (!MessageNotifier.isEnabled(this)) return

        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED

        if (!granted) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                REQ_POST_NOTIFICATIONS
            )
        }
    }

    /**
     * Keeps the chat clear of the status bar and the navigation bar.
     *
     * targetSdk 35 means the window is laid out edge to edge, so without this
     * the red toolbar draws underneath the clock and the last bubble sits behind
     * the navigation buttons. The toolbar gets top padding and the list gets
     * bottom padding, which keeps the chat background running edge to edge
     * behind both bars instead of leaving letterbox strips.
     *
     * requestApplyInsets matters: the first inset dispatch happens during the
     * initial layout pass, which can be before these listeners are attached. An
     * earlier version of this without it silently never fired.
     */
    private fun applyWindowInsets() {
        // The inner LinearLayout, not the CardView wrapping it: androidx
        // CardView intercepts setPadding for its own shadow/corner insets, so
        // padding the card is silently discarded and the title keeps colliding
        // with the clock.
        val toolbar = findViewById<View>(R.id.toolbar_inner)
        val toolbarBasePadding = toolbar.paddingTop
        val listBasePadding = recycler.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.root)) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars()
            )

            toolbar.updatePadding(top = toolbarBasePadding + bars.top)
            recycler.updatePadding(bottom = listBasePadding + bars.bottom)

            // The jump-to-latest button would otherwise sit on the nav bar.
            (fabScrollBottom.layoutParams as? ViewGroup.MarginLayoutParams)?.let { params ->
                params.bottomMargin = (16 * resources.displayMetrics.density).toInt() + bars.bottom
                fabScrollBottom.layoutParams = params
            }

            insets
        }

        // Status bar tinted to match the toolbar so the two read as one surface.
        window.statusBarColor = ContextCompat.getColor(this, R.color.quantum_red)

        ViewCompat.requestApplyInsets(findViewById(R.id.root))
    }

    /**
     * Swipe a bubble away to delete it.
     *
     * Only message rows are swipeable — a day separator or the unread marker has
     * nothing to delete, and letting them swipe would look broken.
     */
    @Suppress("DEPRECATION")
    private fun attachSwipeToDelete() {
        val callback = object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT) {
            override fun onMove(
                rv: RecyclerView,
                a: RecyclerView.ViewHolder,
                b: RecyclerView.ViewHolder
            ) = false

            override fun getSwipeDirs(
                rv: RecyclerView,
                viewHolder: RecyclerView.ViewHolder
            ): Int = if (adapter.messageAt(viewHolder.adapterPosition) != null) {
                ItemTouchHelper.LEFT
            } else {
                0
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                val message = adapter.messageAt(viewHolder.adapterPosition)
                if (message == null) {
                    adapter.notifyItemChanged(viewHolder.adapterPosition)
                    return
                }
                // Confirm rather than delete outright: a swipe is easy to do by
                // accident while scrolling, and this cannot be undone.
                confirmDelete(message) {
                    // Restore the row if the user backs out.
                    adapter.notifyItemChanged(viewHolder.adapterPosition)
                }
            }
        }
        ItemTouchHelper(callback).attachToRecyclerView(recycler)
    }

    private fun setupRecycler() {
        adapter = MentorChatAdapter(
            onMessageClick = { toggleExpand(it) },
            onMessageLongClick = { showMessageOptions(it) },
            onAttachmentClick = { openAttachment(it) },
            onToggleExpand = { toggleExpand(it) }
        )

        // stackFromEnd is what makes this read as a chat: the newest message
        // sits at the bottom and a short conversation hugs the input area
        // instead of floating at the top of an empty screen.
        layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        recycler.layoutManager = layoutManager
        recycler.adapter = adapter
        attachSwipeToDelete()

        recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                markVisibleAsRead()

                // Only offer "jump to latest" when there is a latest to jump to.
                val atBottom = !rv.canScrollVertically(1)
                fabScrollBottom.visibility = if (atBottom) View.GONE else View.VISIBLE
            }
        })
    }

    private fun setupListeners() {
        findViewById<ImageButton>(R.id.btn_back).setOnClickListener { finish() }
        findViewById<ImageButton>(R.id.btn_mark_all_read).setOnClickListener { markAllAsRead() }

        swipeRefresh.setOnRefreshListener { loadMessages(firstLoad = false) }

        filterChips.setOnCheckedStateChangeListener { _, _ -> rebuild() }

        fabScrollBottom.setOnClickListener {
            val last = (adapter.itemCount - 1).coerceAtLeast(0)
            recycler.smoothScrollToPosition(last)
        }
    }

    // ── Loading ───────────────────────────────────────────────────────────

    private fun loadMessages(firstLoad: Boolean) {
        if (firstLoad) {
            // Cached first so the conversation is on screen immediately and the
            // screen still works with no connection. Replaced wholesale as soon
            // as the network answers.
            val cached = MessageCache.load(this)
            if (cached.isNotEmpty()) {
                allMessages = cached.sortedBy { sortKeyOf(it) }
                initialUnreadIds = allMessages.filter { !it.isRead }.map { it.id }.toSet()
                rebuild()
                scrollToStartingPoint()
            } else {
                progressBar.visibility = View.VISIBLE
            }
        }

        scope.launch {
            try {
                val inbox = MessagesApi.list(licenseKey)

                // Cache mirrors exactly what the server returned. Merging would
                // keep showing messages the admin has since recalled.
                MessageCache.save(this@MentorMessagesActivity, inbox.messages)

                // The API sorts newest first; a chat reads downwards through
                // time, so the view order is reversed here and nowhere else.
                allMessages = inbox.messages.sortedBy { sortKeyOf(it) }

                if (firstLoad) {
                    initialUnreadIds = allMessages.filter { !it.isRead }.map { it.id }.toSet()
                }

                // Anything already read on the server should never be re-sent.
                markedRead.addAll(allMessages.filter { it.isRead }.map { it.id })

                tvSubtitle.text = resources.getQuantityString(
                    R.plurals.chat_subtitle_count, allMessages.size, allMessages.size
                )

                rebuild()
                if (firstLoad) scrollToStartingPoint()
                consumePendingOpen()

                // Whatever is on screen right now counts as seen.
                recycler.post { markVisibleAsRead() }

            } catch (e: MessagesApi.LicenseException) {
                // Retrying cannot fix an invalid or deactivated licence.
                UiFeedback.persistent(
                    this@MentorMessagesActivity,
                    getString(R.string.chat_license_problem),
                    getString(R.string.chat_activate)
                ) { openLicenceScreen() }
            } catch (e: Exception) {
                // Cached messages stay on screen; the bar explains why they may
                // be stale rather than blanking the conversation.
                UiFeedback.error(
                    this@MentorMessagesActivity,
                    getString(R.string.chat_load_failed),
                    getString(R.string.action_retry)
                ) { loadMessages(firstLoad) }
            } finally {
                progressBar.visibility = View.GONE
                swipeRefresh.isRefreshing = false
            }
        }
    }

    /** Falls back to id order when neither timestamp form is usable. */
    private fun sortKeyOf(message: MentorMessage): Long =
        message.sentAtMillis() ?: message.id.toLong()

    private fun openLicenceScreen() {
        startActivity(Intent(this, LicenseActivity::class.java))
    }

    // ── List construction ─────────────────────────────────────────────────

    /**
     * Rebuilds the visible list: filter, then insert day headers and the unread
     * marker. Cheap enough to redo wholesale because DiffUtil turns it into the
     * minimum set of animations.
     */
    private fun rebuild() {
        val filtered = when {
            // Messages that were unread when the screen opened stay in this
            // filter even after they mark themselves read, otherwise a message
            // would vanish from under the user while they were reading it.
            chipUnread.isChecked ->
                allMessages.filter { !it.isRead || initialUnreadIds.contains(it.id) }
            chipImportant.isChecked ->
                allMessages.filter {
                    it.priority.equals("high", true) || it.priority.equals("urgent", true)
                }
            else -> allMessages
        }

        val items = mutableListOf<ChatItem>()
        var lastDayKey: String? = null
        var lastSender: String? = null
        var unreadInserted = false
        val unreadCount = initialUnreadIds.size

        filtered.forEach { message ->
            val date = MentorChatAdapter.parseTimestamp(message.timestamp)

            if (date != null) {
                val dayKey = MentorChatAdapter.dayKeyOf(date)
                if (dayKey != lastDayKey) {
                    items.add(ChatItem.DayHeader(MentorChatAdapter.dayLabelOf(date), dayKey))
                    lastDayKey = dayKey
                    // A new day always reintroduces the sender.
                    lastSender = null
                }
            }

            if (!unreadInserted && unreadCount > 0 && initialUnreadIds.contains(message.id)) {
                items.add(ChatItem.UnreadDivider(unreadCount))
                unreadInserted = true
                dividerPlaced = true
                lastSender = null
            }

            items.add(
                ChatItem.Message(
                    message = message,
                    showSender = message.mentorName != lastSender,
                    expanded = expandedIds.contains(message.id)
                )
            )
            lastSender = message.mentorName
        }

        adapter.submitList(items)

        val isEmpty = items.isEmpty()
        emptyState.visibility = if (isEmpty) View.VISIBLE else View.GONE
        recycler.visibility = if (isEmpty) View.GONE else View.VISIBLE
    }

    /** Land on the unread marker if there is one, otherwise on the newest message. */
    private fun scrollToStartingPoint() {
        recycler.post {
            val target = if (dividerPlaced) {
                adapter.currentList.indexOfFirst { it is ChatItem.UnreadDivider }
            } else {
                adapter.itemCount - 1
            }
            if (target >= 0) layoutManager.scrollToPositionWithOffset(target, 0)
        }
    }

    /**
     * Opens the message a notification pointed at, once the list has loaded.
     *
     * Zeroed after use so a rotation does not reopen it — the user has already
     * been taken there.
     */
    private fun consumePendingOpen() {
        if (pendingOpenMessageId == 0) return
        val target = allMessages.firstOrNull { it.id == pendingOpenMessageId }
        pendingOpenMessageId = 0

        if (target == null) return
        val index = adapter.currentList.indexOfFirst {
            it is ChatItem.Message && it.message.id == target.id
        }
        if (index >= 0) recycler.post { layoutManager.scrollToPositionWithOffset(index, 0) }

        // detail.php marks it read server-side, so no separate read.php call.
        scope.launch {
            runCatching { MessagesApi.detail(licenseKey, target.id) }
        }
    }

    // ── Read state ────────────────────────────────────────────────────────

    /**
     * Marks every message currently on screen as read.
     *
     * Server calls are deduped through [markedRead] because this runs on every
     * scroll frame — without it a slow scroll would fire the same POST dozens of
     * times.
     */
    private fun markVisibleAsRead() {
        // Must have actually been on screen, not merely passed through.
        val onScreenFor = System.currentTimeMillis() - visibleSince
        if (visibleSince == 0L || onScreenFor < READ_DWELL_MILLIS) {
            recycler.postDelayed({ markVisibleAsRead() }, READ_DWELL_MILLIS - onScreenFor + 50)
            return
        }

        val first = layoutManager.findFirstVisibleItemPosition()
        val last = layoutManager.findLastVisibleItemPosition()
        if (first == RecyclerView.NO_POSITION || last == RecyclerView.NO_POSITION) return

        for (position in first..last) {
            val message = adapter.messageAt(position) ?: continue
            if (message.isRead || markedRead.contains(message.id)) continue

            markedRead.add(message.id)
            markMessageAsRead(message.id)
        }
    }

    private fun markMessageAsRead(messageId: Int) {
        scope.launch {
            try {
                MessagesApi.markRead(licenseKey, messageId = messageId)
                allMessages = allMessages.map {
                    if (it.id == messageId) it.copy(isRead = true) else it
                }
            } catch (e: Exception) {
                // Allow a retry on the next scroll rather than losing the read
                // permanently to one dropped request.
                markedRead.remove(messageId)
            }
        }
    }

    private fun markAllAsRead() {
        scope.launch {
            try {
                MessagesApi.markRead(licenseKey, all = true)
                allMessages = allMessages.map { it.copy(isRead = true) }
                markedRead.addAll(allMessages.map { it.id })
                rebuild()
                UiFeedback.success(this@MentorMessagesActivity, getString(R.string.chat_all_read))
            } catch (e: Exception) {
                UiFeedback.error(this@MentorMessagesActivity, "Failed to mark all as read")
            }
        }
    }

    // ── Message actions ───────────────────────────────────────────────────

    private fun toggleExpand(message: MentorMessage) {
        if (!expandedIds.add(message.id)) expandedIds.remove(message.id)
        rebuild()
    }

    private fun showMessageOptions(message: MentorMessage) {
        val labels = arrayOf(
            getString(R.string.chat_open_full),
            getString(R.string.chat_copy),
            getString(R.string.chat_delete)
        )

        AlertDialog.Builder(this)
            .setItems(labels) { _, which ->
                when (which) {
                    0 -> openMessageDetail(message)
                    1 -> copyMessage(message)
                    2 -> confirmDelete(message)
                }
            }
            .show()
    }

    private fun copyMessage(message: MentorMessage) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = listOf(message.subject, message.message)
            .filter { it.isNotBlank() }
            .joinToString("\n\n")
        clipboard.setPrimaryClip(ClipData.newPlainText("Mentor message", text))
        UiFeedback.success(this, getString(R.string.chat_copied))
    }

    private fun confirmDelete(message: MentorMessage, onCancel: () -> Unit = {}) {
        AlertDialog.Builder(this)
            .setTitle(R.string.chat_delete)
            // Says plainly that this is a personal copy — the mentor still has
            // the message and other traders still see it.
            .setMessage(getString(R.string.chat_delete_hint))
            .setPositiveButton("Delete") { _, _ -> deleteMessage(message) }
            .setNegativeButton(android.R.string.cancel) { _, _ -> onCancel() }
            .setOnCancelListener { onCancel() }
            .show()
    }

    private fun deleteMessage(message: MentorMessage) {
        scope.launch {
            try {
                val ok = MessagesApi.delete(licenseKey, messageId = message.id)

                if (ok) {
                    allMessages = allMessages.filterNot { it.id == message.id }
                    MessageCache.save(this@MentorMessagesActivity, allMessages)
                    rebuild()
                } else {
                    UiFeedback.error(this@MentorMessagesActivity, "Could not delete message")
                }
            } catch (e: Exception) {
                UiFeedback.error(this@MentorMessagesActivity, "Could not delete message")
            }
        }
    }

    private fun openMessageDetail(message: MentorMessage) {
        startActivity(
            Intent(this, MessageDetailActivity::class.java)
                .putExtra("MESSAGE", message)
                .putExtra("LICENSE_KEY", licenseKey)
        )
    }

    private fun openAttachment(message: MentorMessage) {
        val url = message.attachmentUrl ?: return
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            UiFeedback.error(this, "Cannot open attachment")
        }
    }

    override fun onResume() {
        super.onResume()
        visibleSince = System.currentTimeMillis()
        // Refresh without resetting the unread divider or the scroll position.
        if (allMessages.isNotEmpty()) loadMessages(firstLoad = false)
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }
}
