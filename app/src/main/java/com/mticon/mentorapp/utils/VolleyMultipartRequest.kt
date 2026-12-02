package com.mticon.mentorapp.utils

import com.android.volley.NetworkResponse
import com.android.volley.Request
import com.android.volley.Response
import com.android.volley.toolbox.HttpHeaderParser
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

open class VolleyMultipartRequest(
    method: Int,
    url: String,
    private val listener: Response.Listener<NetworkResponse>,
    errorListener: Response.ErrorListener
) : Request<NetworkResponse>(method, url, errorListener) {

    private val boundary = "apiclient-${System.currentTimeMillis()}"
    private val lineEnd = "\r\n"
    private val twoHyphens = "--"

    override fun getBodyContentType(): String {
        return "multipart/form-data; boundary=$boundary"
    }

    override fun getBody(): ByteArray {
        val byteArrayOutputStream = ByteArrayOutputStream()
        val dataOutputStream = DataOutputStream(byteArrayOutputStream)

        try {
            // Add text parameters
            getParams()?.forEach { (key, value) ->
                dataOutputStream.writeBytes(twoHyphens + boundary + lineEnd)
                dataOutputStream.writeBytes("Content-Disposition: form-data; name=\"$key\"$lineEnd")
                dataOutputStream.writeBytes(lineEnd)
                dataOutputStream.writeBytes(value)
                dataOutputStream.writeBytes(lineEnd)
            }

            // Add file data
            getByteData()?.forEach { (key, dataPart) ->
                dataOutputStream.writeBytes(twoHyphens + boundary + lineEnd)
                dataOutputStream.writeBytes("Content-Disposition: form-data; name=\"$key\"; filename=\"${dataPart.fileName}\"$lineEnd")
                dataOutputStream.writeBytes("Content-Type: ${dataPart.type}$lineEnd")
                dataOutputStream.writeBytes(lineEnd)
                dataOutputStream.write(dataPart.data)
                dataOutputStream.writeBytes(lineEnd)
            }

            dataOutputStream.writeBytes(twoHyphens + boundary + twoHyphens + lineEnd)

            return byteArrayOutputStream.toByteArray()
        } finally {
            dataOutputStream.flush()
            dataOutputStream.close()
        }
    }

    override fun parseNetworkResponse(response: NetworkResponse): Response<NetworkResponse> {
        return Response.success(response, HttpHeaderParser.parseCacheHeaders(response))
    }

    override fun deliverResponse(response: NetworkResponse) {
        listener.onResponse(response)
    }

    open fun getByteData(): Map<String, DataPart>? = null

    class DataPart(val fileName: String, val data: ByteArray, val type: String = "image/jpeg")
}