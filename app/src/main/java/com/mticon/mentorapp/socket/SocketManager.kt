package com.mticon.mentorapp.socket

import android.content.Context
import android.util.Log
import com.mticon.mentorapp.database.CommunityDatabase
import com.mticon.mentorapp.database.LocalPost
import io.socket.client.IO
import io.socket.client.Socket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.URISyntaxException
import java.util.*

class SocketManager private constructor(private val context: Context) {

    private var socket: Socket? = null
    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    val connectionState: StateFlow<ConnectionState> = _connectionState

    private val database = CommunityDatabase.getDatabase(context)
    private val scope = CoroutineScope(Dispatchers.IO)

    companion object {
        private const val TAG = "SocketManager"
        private const val SOCKET_URL = com.mticon.mentorapp.api.ApiConfig.SOCKET_URL

        @Volatile
        private var instance: SocketManager? = null

        fun getInstance(context: Context): SocketManager {
            return instance ?: synchronized(this) {
                instance ?: SocketManager(context.applicationContext).also { instance = it }
            }
        }
    }

    // Callbacks
    var onNewPost: ((postUuid: String, userId: Int) -> Unit)? = null
    var onNewMessage: ((messageUuid: String, senderId: Int, roomUuid: String) -> Unit)? = null
    var onPostContentReceived: ((postUuid: String, content: String) -> Unit)? = null
    var onUserOnline: ((userId: Int) -> Unit)? = null
    var onUserOffline: ((userId: Int) -> Unit)? = null
    var onPostLiked: ((postUuid: String, userId: Int) -> Unit)? = null
    var onNewComment: ((commentUuid: String, postUuid: String) -> Unit)? = null

    fun connect(userId: Int, authToken: String) {
        try {
            val opts = IO.Options()
            opts.reconnection = true
            opts.reconnectionAttempts = Integer.MAX_VALUE
            opts.reconnectionDelay = 1000
            opts.reconnectionDelayMax = 5000
            opts.timeout = 10000

            socket = IO.socket(SOCKET_URL, opts)

            socket?.let { socketInstance ->
                socketInstance.on(Socket.EVENT_CONNECT) {
                    Log.d(TAG, "Socket connected")
                    _connectionState.value = ConnectionState.CONNECTED
                    socketInstance.emit("authenticate", JSONObject().apply {
                        put("userId", userId)
                        put("token", authToken)
                    })
                }

                socketInstance.on("authenticated") {
                    Log.d(TAG, "Socket authenticated")
                    _connectionState.value = ConnectionState.AUTHENTICATED
                    startHeartbeat()
                }

                socketInstance.on("auth_error") {
                    Log.e(TAG, "Authentication error")
                    _connectionState.value = ConnectionState.ERROR
                    disconnect()
                }

                socketInstance.on(Socket.EVENT_DISCONNECT) {
                    Log.d(TAG, "Socket disconnected")
                    _connectionState.value = ConnectionState.DISCONNECTED
                }

                socketInstance.on(Socket.EVENT_CONNECT_ERROR) { args ->
                    Log.e(TAG, "Connection error: ${args.joinToString()}")
                    _connectionState.value = ConnectionState.ERROR
                }

                // Community events
                socketInstance.on("new_post_notification") { args ->
                    handleNewPostNotification(args[0] as JSONObject)
                }

                socketInstance.on("new_dm_notification") { args ->
                    handleNewDMNotification(args[0] as JSONObject)
                }

                socketInstance.on("post_content_requested") { args ->
                    handlePostContentRequest(args[0] as JSONObject)
                }

                socketInstance.on("post_content_received") { args ->
                    handlePostContentReceived(args[0] as JSONObject)
                }

                socketInstance.on("user_online") { args ->
                    handleUserOnline(args[0] as JSONObject)
                }

                socketInstance.on("user_offline") { args ->
                    handleUserOffline(args[0] as JSONObject)
                }

                socketInstance.on("post_liked") { args ->
                    handlePostLiked(args[0] as JSONObject)
                }

                socketInstance.on("new_comment") { args ->
                    handleNewComment(args[0] as JSONObject)
                }

                socketInstance.connect()
            }
        } catch (e: URISyntaxException) {
            Log.e(TAG, "Error connecting socket - Invalid URI", e)
            _connectionState.value = ConnectionState.ERROR
        } catch (e: Exception) {
            Log.e(TAG, "Error connecting socket", e)
            _connectionState.value = ConnectionState.ERROR
        }
    }

    private fun startHeartbeat() {
        scope.launch {
            while (connectionState.value == ConnectionState.AUTHENTICATED) {
                socket?.emit("heartbeat")
                delay(30000) // every 30 seconds
            }
        }
    }

    // Publish new post
    fun publishPost(post: LocalPost) {
        val postData = JSONObject().apply {
            put("postUuid", post.postUuid)
            put("userId", post.userId)
            put("hasMedia", post.hasMedia)
            put("mediaUrl", post.mediaUrl)
        }
        socket?.emit("new_post", postData)

        Log.d(TAG, "Published post: ${post.postUuid}")
    }

    // Send direct message
    fun sendDirectMessage(messageUuid: String, receiverId: Int, hasMedia: Boolean) {
        val messageData = JSONObject().apply {
            put("messageUuid", messageUuid)
            put("receiverId", receiverId)
            put("hasMedia", hasMedia)
        }
        socket?.emit("send_dm", messageData)

        Log.d(TAG, "Sent DM: $messageUuid to user $receiverId")
    }

    // Request post content (P2P)
    fun requestPostContent(postUuid: String, postUserId: Int) {
        val requestData = JSONObject().apply {
            put("postUuid", postUuid)
            put("postUserId", postUserId)
        }
        socket?.emit("request_post_content", requestData)

        Log.d(TAG, "Requested content for post: $postUuid")
    }

    // Like post
    fun likePost(postUuid: String) {
        socket?.emit("like_post", JSONObject().apply {
            put("postUuid", postUuid)
        })
    }

    // Send comment
    fun sendComment(commentUuid: String, postUuid: String, postUserId: Int) {
        socket?.emit("new_comment", JSONObject().apply {
            put("commentUuid", commentUuid)
            put("postUuid", postUuid)
            put("postUserId", postUserId)
        })
    }

    // Event Handlers
    private fun handleNewPostNotification(data: JSONObject) {
        val postUuid = data.getString("postUuid")
        val userId = data.getInt("userId")

        Log.d(TAG, "New post notification: $postUuid from user $userId")
        onNewPost?.invoke(postUuid, userId)
    }

    private fun handleNewDMNotification(data: JSONObject) {
        val messageUuid = data.getString("messageUuid")
        val senderId = data.getInt("senderId")
        val roomUuid = data.getString("roomUuid")

        Log.d(TAG, "New DM: $messageUuid from user $senderId")
        onNewMessage?.invoke(messageUuid, senderId, roomUuid)
    }

    private fun handlePostContentRequest(data: JSONObject) {
        scope.launch {
            val postUuid = data.getString("postUuid")
            val requesterSocketId = data.getString("requesterSocketId")

            // Get post from local database
            val post = database.postDao().getPostByUuid(postUuid)

            post?.let {
                val responseData = JSONObject().apply {
                    put("postUuid", postUuid)
                    put("content", it.content)
                    put("requesterSocketId", requesterSocketId)
                }
                socket?.emit("send_post_content", responseData)

                Log.d(TAG, "Sent post content for: $postUuid")
            }
        }
    }

    private fun handlePostContentReceived(data: JSONObject) {
        scope.launch {
            val postUuid = data.getString("postUuid")
            val content = data.getString("content")

            // Update local database
            database.postDao().updatePostContent(postUuid, content)

            Log.d(TAG, "Received content for post: $postUuid")
            onPostContentReceived?.invoke(postUuid, content)
        }
    }

    private fun handleUserOnline(data: JSONObject) {
        val userId = data.getInt("userId")
        Log.d(TAG, "User online: $userId")
        onUserOnline?.invoke(userId)
    }

    private fun handleUserOffline(data: JSONObject) {
        val userId = data.getInt("userId")
        Log.d(TAG, "User offline: $userId")
        onUserOffline?.invoke(userId)
    }

    private fun handlePostLiked(data: JSONObject) {
        val postUuid = data.getString("postUuid")
        val userId = data.getInt("userId")
        Log.d(TAG, "Post $postUuid liked by user $userId")
        onPostLiked?.invoke(postUuid, userId)
    }

    private fun handleNewComment(data: JSONObject) {
        val commentUuid = data.getString("commentUuid")
        val postUuid = data.getString("postUuid")
        Log.d(TAG, "New comment on post $postUuid")
        onNewComment?.invoke(commentUuid, postUuid)
    }

    fun disconnect() {
        socket?.disconnect()
        socket?.off()
        _connectionState.value = ConnectionState.DISCONNECTED
    }

    fun isConnected(): Boolean {
        return connectionState.value == ConnectionState.AUTHENTICATED
    }
}

enum class ConnectionState {
    DISCONNECTED,
    CONNECTED,
    AUTHENTICATED,
    ERROR
}