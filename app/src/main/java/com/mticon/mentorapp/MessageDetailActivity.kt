package com.mticon.mentorapp

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import com.mticon.mentorapp.models.MentorMessage
import com.mticon.mentorapp.api.ApiService
import com.mticon.mentorapp.api.MessagingApiService
import kotlinx.coroutines.*
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*
import java.util.regex.Pattern

class MessageDetailActivity : AppCompatActivity() {

    private lateinit var tvSubject: TextView
    private lateinit var tvMentorName: TextView
    private lateinit var tvTimestamp: TextView
    private lateinit var tvMessageContent: TextView
    private lateinit var attachmentSection: LinearLayout
    private lateinit var attachmentCard: CardView
    private lateinit var priorityBadgeCard: CardView
    private lateinit var priorityBadgeLayout: LinearLayout
    private lateinit var tvPriorityText: TextView

    private lateinit var message: MentorMessage
    private var licenseKey: String = ""

    private val scope = CoroutineScope(Dispatchers.Main + Job())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_message_detail)

        // Get message from intent
        message = intent.getSerializableExtra("MESSAGE") as? MentorMessage ?: run {
            Toast.makeText(this, "Error loading message", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        licenseKey = intent.getStringExtra("LICENSE_KEY") ?: ""

        initViews()
        setupListeners()
        displayMessage()
    }

    private fun initViews() {
        tvSubject = findViewById(R.id.tv_subject)
        tvMentorName = findViewById(R.id.tv_mentor_name)
        tvTimestamp = findViewById(R.id.tv_timestamp)
        tvMessageContent = findViewById(R.id.tv_message_content)
        attachmentSection = findViewById(R.id.attachment_section)
        attachmentCard = findViewById(R.id.attachment_card)
        priorityBadgeCard = findViewById(R.id.priority_badge_card)
        priorityBadgeLayout = findViewById(R.id.priority_badge_layout)
        tvPriorityText = findViewById(R.id.tv_priority_text)
    }

    private fun setupListeners() {
        findViewById<ImageButton>(R.id.btn_back).setOnClickListener {
            finish()
        }

        findViewById<ImageButton>(R.id.btn_delete).setOnClickListener {
            showDeleteConfirmation()
        }

        attachmentCard.setOnClickListener {
            openAttachment()
        }
    }

    private fun displayMessage() {
        tvSubject.text = message.subject
        tvMentorName.text = message.mentorName
        tvTimestamp.text = formatFullTimestamp(message.timestamp)

        // Make links clickable in message content
        makeLinksClickable(tvMessageContent, message.message)

        // Show priority badge if high or urgent
        if (message.priority == "high" || message.priority == "urgent") {
            priorityBadgeCard.visibility = View.VISIBLE
            tvPriorityText.text = message.priority.uppercase(Locale.getDefault()) + " PRIORITY"

            // Change color based on priority
            val bgColor = if (message.priority == "urgent") {
                resources.getColor(android.R.color.holo_red_dark, null)
            } else {
                resources.getColor(android.R.color.holo_orange_dark, null)
            }
            priorityBadgeLayout.setBackgroundColor(bgColor)
        }

        // Show attachment if available
        if (!message.attachmentUrl.isNullOrEmpty()) {
            attachmentSection.visibility = View.VISIBLE
        }
    }

    private fun makeLinksClickable(textView: TextView, content: String) {
        // First set the text
        textView.text = content

        // Enable link movement
        textView.movementMethod = LinkMovementMethod.getInstance()

        // Find and make URLs clickable
        val spannableString = SpannableString(content)

        // URL pattern matching
        val urlPattern = Pattern.compile(
            "(?:^|[\\W])((ht|f)tp(s?):\\/\\/|www\\.)"
                    + "(([\\w\\-]+\\.){1,}?([\\w\\-.~]+\\/?)*"
                    + "[\\p{Alnum}.,%_=?&#\\-+()\\[\\]\\*$~@!:/{};']*)",
            Pattern.CASE_INSENSITIVE or Pattern.MULTILINE or Pattern.DOTALL
        )

        val matcher = urlPattern.matcher(content)

        while (matcher.find()) {
            val start = matcher.start(1)
            val end = matcher.end()
            var url = content.substring(start, end)

            // Add http:// if missing
            if (!url.startsWith("http://") && !url.startsWith("https://")) {
                url = "http://$url"
            }

            val clickableSpan = object : ClickableSpan() {
                override fun onClick(widget: View) {
                    openUrl(url)
                }

                override fun updateDrawState(ds: android.text.TextPaint) {
                    super.updateDrawState(ds)
                    ds.isUnderlineText = true
                    ds.color = resources.getColor(com.mticon.mentorapp.R.color.quantum_red, null)
                }
            }

            spannableString.setSpan(clickableSpan, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }

        textView.text = spannableString
    }

    private fun openUrl(url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "Cannot open link", Toast.LENGTH_SHORT).show()
        }
    }

    private fun formatFullTimestamp(timestamp: String): String {
        return try {
            val inputFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
            val outputFormat = SimpleDateFormat("MMMM dd, yyyy 'at' hh:mm a", Locale.getDefault())
            val date = inputFormat.parse(timestamp)
            date?.let { outputFormat.format(it) } ?: timestamp
        } catch (e: Exception) {
            timestamp
        }
    }

    private fun openAttachment() {
        message.attachmentUrl?.let { url ->
            try {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    data = Uri.parse(url)
                }
                startActivity(intent)
            } catch (e: Exception) {
                Toast.makeText(this, "Cannot open attachment", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showDeleteConfirmation() {
        AlertDialog.Builder(this)
            .setTitle("Delete Message")
            .setMessage("Are you sure you want to delete this message? This action cannot be undone.")
            .setPositiveButton("Delete") { _, _ ->
                deleteMessage()
            }
            .setNegativeButton("Cancel", null)
            .setIcon(android.R.drawable.ic_dialog_alert)
            .show()
    }

    private fun deleteMessage() {
        // Show progress
        val progressDialog = AlertDialog.Builder(this)
            .setMessage("Deleting message...")
            .setCancelable(false)
            .create()

        progressDialog.show()

        scope.launch {
            try {
                val success = withContext(Dispatchers.IO) {
                    val url = "${MessagingApiService.BASE_URL}/delete_message.php"
                    val params = mapOf(
                        "message_id" to message.id.toString(),
                        "license_key" to licenseKey,
                        "device_id" to ApiService.getDeviceId(this@MessageDetailActivity)
                    )
                    val response = MessagingApiService.post(url, params)

                    // Parse JSON response
                    try {
                        val jsonResponse = JSONObject(response)
                        jsonResponse.optBoolean("success", false)
                    } catch (e: Exception) {
                        // Fallback to string check
                        response.contains("\"success\":true")
                    }
                }

                progressDialog.dismiss()

                if (success) {
                    Toast.makeText(
                        this@MessageDetailActivity,
                        "Message deleted successfully",
                        Toast.LENGTH_SHORT
                    ).show()
                    setResult(RESULT_OK) // Notify calling activity
                    finish()
                } else {
                    Toast.makeText(
                        this@MessageDetailActivity,
                        "Failed to delete message",
                        Toast.LENGTH_SHORT
                    ).show()
                }

            } catch (e: Exception) {
                progressDialog.dismiss()
                e.printStackTrace()
                Toast.makeText(
                    this@MessageDetailActivity,
                    "Error: ${e.message}",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }
}