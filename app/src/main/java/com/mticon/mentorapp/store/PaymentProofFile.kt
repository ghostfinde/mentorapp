package com.mticon.mentorapp.store

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

internal object PaymentProofFile {
    val types get() = arrayOf("application/pdf", "image/jpeg", "image/png")
    private const val MAX_BYTES = 2 * 1024 * 1024

    suspend fun displayName(resolver: ContentResolver, uri: Uri): String = withContext(Dispatchers.IO) {
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0)?.take(180) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Selected document"
    }

    suspend fun read(resolver: ContentResolver, uri: Uri): ByteArray = withContext(Dispatchers.IO) {
        val stream = resolver.openInputStream(uri) ?: throw IllegalArgumentException("Couldn't open that file.")
        stream.use { input ->
            val buffer = ByteArray(8192)
            val out = ByteArrayOutputStream()
            while (true) {
                val count = input.read(buffer)
                if (count == -1) break
                require(out.size() + count <= MAX_BYTES) { "Proof must be 2 MB or smaller." }
                out.write(buffer, 0, count)
            }
            require(out.size() > 0) { "Choose a file with content." }
            out.toByteArray()
        }
    }
}
