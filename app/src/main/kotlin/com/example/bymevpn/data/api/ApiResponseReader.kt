package com.example.bymevpn.data.api

import java.io.ByteArrayOutputStream
import java.io.InputStream
import org.json.JSONArray
import org.json.JSONObject

/**
 * Reads API payloads with a hard memory bound and accepts only documented JSON
 * response shapes. An empty body remains valid for endpoints returning HTTP 204.
 */
internal object ApiResponseReader {
    const val DEFAULT_MAX_RESPONSE_BYTES = 2 * 1024 * 1024
    private const val BUFFER_SIZE = 8 * 1024

    fun readBounded(
        input: InputStream?,
        maxBytes: Int = DEFAULT_MAX_RESPONSE_BYTES
    ): String {
        require(maxBytes > 0) { "Response size limit must be positive" }
        if (input == null) return ""

        return input.use { stream ->
            val output = ByteArrayOutputStream(minOf(maxBytes, BUFFER_SIZE))
            val buffer = ByteArray(BUFFER_SIZE)
            var total = 0

            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break

                // InputStream implementations should not return zero for a non-empty
                // buffer, but handle it defensively to avoid a tight no-progress loop.
                if (count == 0) {
                    val singleByte = stream.read()
                    if (singleByte < 0) break
                    if (total == maxBytes) {
                        throw ApiError("RESPONSE_TOO_LARGE", "Backend response exceeded the allowed size")
                    }
                    output.write(singleByte)
                    total++
                    continue
                }

                if (count > maxBytes - total) {
                    throw ApiError("RESPONSE_TOO_LARGE", "Backend response exceeded the allowed size")
                }
                output.write(buffer, 0, count)
                total += count
            }

            String(output.toByteArray(), Charsets.UTF_8)
        }
    }

    fun parseSuccessfulResponse(response: String): JSONObject {
        if (response.isBlank()) return JSONObject()

        val trimmed = response.trim()
        return try {
            when {
                trimmed.startsWith("{") -> JSONObject(trimmed)
                trimmed.startsWith("[") -> {
                    val array = JSONArray(trimmed)
                    JSONObject().apply {
                        put("raw_array", array)
                        put("raw", trimmed)
                    }
                }
                else -> throw ApiError("INVALID_RESPONSE", "Backend returned malformed JSON")
            }
        } catch (error: ApiError) {
            throw error
        } catch (_: Exception) {
            throw ApiError("INVALID_RESPONSE", "Backend returned malformed JSON")
        }
    }
}
