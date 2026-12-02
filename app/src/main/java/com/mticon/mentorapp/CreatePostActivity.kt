package com.mticon.mentorapp

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import androidx.core.content.ContextCompat
import com.android.volley.Request
import com.android.volley.toolbox.JsonObjectRequest
import com.android.volley.toolbox.Volley
import com.bumptech.glide.Glide
import de.hdodenhof.circleimageview.CircleImageView
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.*

class CreatePostActivity : AppCompatActivity() {

    private lateinit var btnClose: ImageView
    private lateinit var btnPost: CardView
    private lateinit var progressPost: ProgressBar
    private lateinit var tvPostButtonText: TextView
    private lateinit var ivUserAvatar: CircleImageView
    private lateinit var tvDisplayName: TextView
    private lateinit var tvUsername: TextView
    private lateinit var etPostContent: EditText
    private lateinit var tvCharCount: TextView
    private lateinit var imagePreviewContainer: RelativeLayout
    private lateinit var ivSelectedImage: ImageView
    private lateinit var btnRemoveImage: ImageView
    private lateinit var btnAddImage: LinearLayout

    private var selectedImageUri: Uri? = null
    private var currentUserId: Int = 0
    private var currentUsername: String = ""

    private val imagePickerLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            selectedImageUri = it
            showImagePreview(it)
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            openImagePicker()
        } else {
            Toast.makeText(this, "Permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_create_post)

        initViews()
        loadUserData()
        setupListeners()
    }

    private fun initViews() {
        btnClose = findViewById(R.id.btnClose)
        btnPost = findViewById(R.id.btnPost)
        progressPost = findViewById(R.id.progressPost)
        tvPostButtonText = findViewById(R.id.tvPostButtonText)
        ivUserAvatar = findViewById(R.id.ivUserAvatar)
        tvDisplayName = findViewById(R.id.tvDisplayName)
        tvUsername = findViewById(R.id.tvUsername)
        etPostContent = findViewById(R.id.etPostContent)
        tvCharCount = findViewById(R.id.tvCharCount)
        imagePreviewContainer = findViewById(R.id.imagePreviewContainer)
        ivSelectedImage = findViewById(R.id.ivSelectedImage)
        btnRemoveImage = findViewById(R.id.btnRemoveImage)
        btnAddImage = findViewById(R.id.btnAddImage)
    }

    private fun loadUserData() {
        val prefs = getSharedPreferences("community_prefs", Context.MODE_PRIVATE)
        currentUserId = prefs.getInt("user_id", 0)
        currentUsername = prefs.getString("username", "") ?: ""
        val displayName = prefs.getString("display_name", currentUsername) ?: currentUsername
        val avatarUrl = prefs.getString("avatar_url", null)

        tvDisplayName.text = displayName
        tvUsername.text = "@$currentUsername"

        if (avatarUrl != null) {
            Glide.with(this)
                .load(avatarUrl)
                .placeholder(R.drawable.app_logo)
                .into(ivUserAvatar)
        }
    }

    private fun setupListeners() {
        btnClose.setOnClickListener { finish() }

        btnPost.setOnClickListener {
            createPost()
        }

        etPostContent.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val length = s?.length ?: 0
                tvCharCount.text = "$length/500"

                // Change color when approaching limit
                if (length > 450) {
                    tvCharCount.setTextColor(ContextCompat.getColor(this@CreatePostActivity, android.R.color.holo_red_dark))
                } else {
                    tvCharCount.setTextColor(ContextCompat.getColor(this@CreatePostActivity, android.R.color.darker_gray))
                }
            }
        })

        btnAddImage.setOnClickListener {
            checkPermissionAndOpenPicker()
        }

        btnRemoveImage.setOnClickListener {
            removeImage()
        }

        findViewById<LinearLayout>(R.id.btnAddChart).setOnClickListener {
            Toast.makeText(this, "Chart upload coming soon", Toast.LENGTH_SHORT).show()
        }
    }

    private fun checkPermissionAndOpenPicker() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            // Android 13+
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.READ_MEDIA_IMAGES
                ) == PackageManager.PERMISSION_GRANTED
            ) {
                openImagePicker()
            } else {
                permissionLauncher.launch(Manifest.permission.READ_MEDIA_IMAGES)
            }
        } else {
            // Android 12 and below
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.READ_EXTERNAL_STORAGE
                ) == PackageManager.PERMISSION_GRANTED
            ) {
                openImagePicker()
            } else {
                permissionLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }
    }

    private fun openImagePicker() {
        imagePickerLauncher.launch("image/*")
    }

    private fun showImagePreview(uri: Uri) {
        imagePreviewContainer.visibility = View.VISIBLE
        Glide.with(this)
            .load(uri)
            .into(ivSelectedImage)
    }

    private fun removeImage() {
        selectedImageUri = null
        imagePreviewContainer.visibility = View.GONE
    }

    private fun createPost() {
        val content = etPostContent.text.toString().trim()

        if (content.isEmpty() && selectedImageUri == null) {
            Toast.makeText(this, "Please write something or add an image", Toast.LENGTH_SHORT).show()
            return
        }

        if (currentUserId == 0) {
            Toast.makeText(this, "Please login first", Toast.LENGTH_SHORT).show()
            return
        }

        // Show loading
        progressPost.visibility = View.VISIBLE
        tvPostButtonText.text = "Posting..."
        btnPost.isEnabled = false

        // Generate UUID for post
        val postUuid = UUID.randomUUID().toString()

        // TODO: If image is selected, upload it first and get URL
        // For now, we'll just create the post without image

        val url = com.mticon.mentorapp.api.ApiConfig.url("community/create_post.php")

        val params = JSONObject().apply {
            put("post_uuid", postUuid)
            put("user_id", currentUserId)
            put("has_media", if (selectedImageUri != null) 1 else 0)
            // put("media_url", mediaUrl) // After image upload
        }

        val request = JsonObjectRequest(
            Request.Method.POST, url, params,
            { response ->
                val success = response.optBoolean("success", false)

                if (success) {
                    // TODO: Store post content locally in Room database
                    // For now, just show success message

                    Toast.makeText(this, "Post created successfully! 🎉", Toast.LENGTH_SHORT).show()

                    // Return to community with refresh flag
                    val resultIntent = Intent().apply {
                        putExtra("refresh_feed", true)
                    }
                    setResult(RESULT_OK, resultIntent)
                    finish()
                } else {
                    progressPost.visibility = View.GONE
                    tvPostButtonText.text = "Post"
                    btnPost.isEnabled = true

                    val message = response.optString("message", "Failed to create post")
                    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                }
            },
            { error ->
                progressPost.visibility = View.GONE
                tvPostButtonText.text = "Post"
                btnPost.isEnabled = true

                Toast.makeText(this, "Network error: ${error.message}", Toast.LENGTH_SHORT).show()
            }
        )

        Volley.newRequestQueue(this).add(request)
    }
}