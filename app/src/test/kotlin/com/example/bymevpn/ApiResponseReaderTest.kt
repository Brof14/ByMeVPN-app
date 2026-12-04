package com.example.bymevpn

import com.example.bymevpn.data.api.ApiError
import com.example.bymevpn.data.api.ApiResponseReader
import java.io.ByteArrayInputStream
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ApiResponseReaderTest {
    @Test
    fun readsJsonResponseWithinBound() {
        val response = """{"status":"active"}"""
        val actual = ApiResponseReader.readBounded(
            ByteArrayInputStream(response.toByteArray(Charsets.UTF_8)),
            maxBytes = response.toByteArray(Charsets.UTF_8).size
        )

        assertEquals(response, actual)
        assertEquals("active", ApiResponseReader.parseSuccessfulResponse(actual).getString("status"))
    }

    @Test
    fun acceptsDocumentedArrayResponseShape() {
        val parsed = ApiResponseReader.parseSuccessfulResponse("""[{"id":1}]""")

        assertEquals(1, parsed.getJSONArray("raw_array").length())
        assertEquals("""[{"id":1}]""", parsed.getString("raw"))
    }

    @Test
    fun keepsEmptySuccessBodyCompatibleWithNoContentEndpoints() {
        assertEquals(0, ApiResponseReader.parseSuccessfulResponse("").length())
        assertEquals(0, ApiResponseReader.parseSuccessfulResponse("  ").length())
    }

    @Test
    fun rejectsMalformedNonEmptySuccessBody() {
        assertThrows(ApiError::class.java) {
            ApiResponseReader.parseSuccessfulResponse("""{"status":""")
        }
        assertThrows(ApiError::class.java) {
            ApiResponseReader.parseSuccessfulResponse("backend temporarily unavailable")
        }
    }

    @Test
    fun rejectsBodyLargerThanConfiguredLimit() {
        val body = ByteArray(16) { 'x'.code.toByte() }

        assertThrows(ApiError::class.java) {
            ApiResponseReader.readBounded(ByteArrayInputStream(body), maxBytes = 15)
        }
    }

    @Test
    fun acceptsBodyExactlyAtConfiguredLimit() {
        val body = """{"ok":true}""".toByteArray(Charsets.UTF_8)

        assertEquals(
            JSONObject("""{"ok":true}""").toString(),
            ApiResponseReader.parseSuccessfulResponse(
                ApiResponseReader.readBounded(ByteArrayInputStream(body), maxBytes = body.size)
            ).toString()
        )
    }

    @Test
    fun rejectsNonPositiveLimit() {
        assertThrows(IllegalArgumentException::class.java) {
            ApiResponseReader.readBounded(ByteArrayInputStream(byteArrayOf(1)), maxBytes = 0)
        }
    }
}
