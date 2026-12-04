package com.example.bymevpn

import com.example.bymevpn.data.api.SubscriptionStatus
import com.example.bymevpn.data.subscription.EntitlementJwtVerifier
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64

class EntitlementJwtVerifierTest {
    private val keyPair: KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()
    private val now = 1_800_000_000L
    private val userId = "user-42"
    private val hwid = "installation-id-123"
    private val subscription = SubscriptionStatus(
        status = "active",
        planCode = "1m_d5",
        maxDevices = 5
    )


    @Test
    fun acceptsBackendContractEs256GoldenFixtureInSubscriptionResponseShape() {
        // Golden fixture for the backend's create_entitlement contract: exact header,
        // claims, domain-separated HWID digest, sorted compact JSON and ES256 JOSE
        // r||s format. It uses a disposable test-only private key, never production
        // key material; only the public key and test JWT are embedded here.
        val backendPublicKey = """-----BEGIN PUBLIC KEY-----
MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEXBe1YCoa0PO++f2BqNreCBeWXOVA
hDCAkA80Zf7A1pFVqkbP+4Ik/1dmyv9u8Q+H5zAOM3pLopmLe1sJwTu/AA==
-----END PUBLIC KEY-----"""
        val backendSignedJwt = "eyJhbGciOiJFUzI1NiIsInR5cCI6IkpXVCJ9.eyJhdWQiOiJieW1ldnBuLW1vYmlsZSIsImRldmljZV9oYXNoIjoiNzkxNjM4NTk4YTA0YmMyZTk3ZjY2MTdhNzYxYTM4YzAxZGRlMGQ1YzIxOTNkNjg2OTQ3YzM5MTViZTlhNzkyMyIsImV4cCI6MTgwMDAwMzYwMCwiaWF0IjoxNzk5OTk5OTkwLCJpc3MiOiJieW1ldnBuLWFwaSIsImp0aSI6ImJhY2tlbmQtaW50ZWdyYXRpb24tZ29sZGVuLWZpeHR1cmUtMjAyNjEyMDMiLCJtYXhfZGV2aWNlcyI6MiwibmJmIjoxNzk5OTk5OTkwLCJwbGFuX2NvZGUiOiIxbV9kMiIsInN0YXR1cyI6ImFjdGl2ZSIsInN1YiI6Ijc2NTQzMjEifQ.dM4fZsB-k8siRxG0HAga3CyLV90Us8V6mYl0UMi3bKNZrClm1jygXmCP2_6_dcMYOZdHTAmeYxbnKZuufg2ajQ"
        val response = JSONObject(
            """{"status":"active","plan_code":"1m_d2","max_devices":2,"seconds_remaining":3600,"entitlement":"$backendSignedJwt"}"""
        )
        val parsedSubscription = com.example.bymevpn.data.api.ApiJsonParsers.parseSubscriptionStatus(response)

        assertTrue(
            "Android must verify the backend-contract ES256 JWT from the subscription response",
            EntitlementJwtVerifier.verify(
                jwt = parsedSubscription.entitlement.orEmpty(),
                publicKeyPem = backendPublicKey,
                expectedUserId = "7654321",
                expectedHwid = "integration-test-device-7654321",
                expectedSubscription = parsedSubscription,
                nowSeconds = 1_800_000_000L
            )
        )
        assertFalse(
            "The same signature must not authorize another account",
            EntitlementJwtVerifier.verify(
                jwt = parsedSubscription.entitlement.orEmpty(),
                publicKeyPem = backendPublicKey,
                expectedUserId = "7654322",
                expectedHwid = "integration-test-device-7654321",
                expectedSubscription = parsedSubscription,
                nowSeconds = 1_800_000_000L
            )
        )
        assertFalse(
            "The same signature must not authorize another installation",
            EntitlementJwtVerifier.verify(
                jwt = parsedSubscription.entitlement.orEmpty(),
                publicKeyPem = backendPublicKey,
                expectedUserId = "7654321",
                expectedHwid = "another-installation-device",
                expectedSubscription = parsedSubscription,
                nowSeconds = 1_800_000_000L
            )
        )
    }

    @Test
    fun validSignedEntitlementMatchesAccountDeviceAndSubscription() {
        assertTrue(verify(token()))
    }

    @Test
    fun rejectsWrongIssuerAudienceUserDeviceStatusPlanAndLimit() {
        val changes = listOf(
            "iss" to "other-api",
            "aud" to "other-client",
            "sub" to "another-user",
            "device_hash" to EntitlementJwtVerifier.deviceHash(userId, "other-device"),
            "status" to "expired",
            "plan_code" to "other-plan",
            "max_devices" to 10
        )
        changes.forEach { (claim, value) -> assertFalse("claim $claim must be rejected", verify(token(mapOf(claim to value)))) }
    }

    @Test
    fun rejectsExpiredFutureAndOverlongEntitlements() {
        assertFalse(verify(token(mapOf("exp" to now))))
        assertFalse(verify(token(mapOf("nbf" to now + 61))))
        assertFalse(verify(token(mapOf("iat" to now + 61, "nbf" to now + 61))))
        assertFalse(verify(token(mapOf("exp" to now + 72 * 60 * 60 + 1))))
    }

    @Test
    fun bootstrapEntitlementCannotOutliveItsServerWindow() {
        val bootstrap = SubscriptionStatus(
            status = "trial",
            maxDevices = 2,
            secondsRemaining = 600,
            entitlementBootstrap = true,
            entitlementExpiresAt = now + 600
        )
        val valid = token(
            overrides = mapOf("exp" to now + 300),
            entitlementSubscription = bootstrap
        )
        val tooLong = token(
            overrides = mapOf("exp" to now + 661),
            entitlementSubscription = bootstrap
        )
        assertTrue(verify(valid, bootstrap))
        assertFalse(verify(tooLong, bootstrap))
    }

    @Test
    fun rejectsTamperedPayloadMalformedTokenAndMissingKey() {
        val valid = token()
        val parts = valid.split('.').toMutableList()
        parts[1] = base64Url(JSONObject(mapOf("sub" to "attacker")).toString().toByteArray())
        assertFalse(verify(parts.joinToString(".")))
        assertFalse(verify("not-a-jwt"))
        assertFalse(EntitlementJwtVerifier.verify(valid, "", userId, hwid, subscription, now))
    }

    private fun verify(jwt: String, expected: SubscriptionStatus = subscription) = EntitlementJwtVerifier.verify(
        jwt = jwt,
        publicKeyPem = pem(keyPair.public.encoded),
        expectedUserId = userId,
        expectedHwid = hwid,
        expectedSubscription = expected,
        nowSeconds = now
    )

    private fun token(
        overrides: Map<String, Any> = emptyMap(),
        entitlementSubscription: SubscriptionStatus = subscription
    ): String {
        val header = base64Url("""{"alg":"ES256","typ":"JWT"}""".toByteArray())
        val claims = JSONObject().apply {
            put("iss", "bymevpn-api")
            put("aud", "bymevpn-mobile")
            put("sub", userId)
            put("device_hash", EntitlementJwtVerifier.deviceHash(userId, hwid))
            put("status", entitlementSubscription.status)
            put("plan_code", entitlementSubscription.planCode ?: JSONObject.NULL)
            put("max_devices", entitlementSubscription.maxDevices)
            put("iat", now - 10)
            put("nbf", now - 10)
            put("exp", now + 3600)
            put("jti", "test-token-id")
            overrides.forEach { (key, value) -> put(key, value) }
        }.toString()
        val signingInput = "$header.${base64Url(claims.toByteArray())}"
        val signer = Signature.getInstance("SHA256withECDSA").apply {
            initSign(keyPair.private)
            update(signingInput.toByteArray(Charsets.US_ASCII))
        }
        val rawSignature = derToRaw(signer.sign())
        return "$signingInput.${base64Url(rawSignature)}"
    }

    private fun pem(encodedPublicKey: ByteArray): String =
        "-----BEGIN PUBLIC KEY-----\n${Base64.getMimeEncoder(64, byteArrayOf('\n'.code.toByte())).encodeToString(encodedPublicKey)}\n-----END PUBLIC KEY-----"

    private fun base64Url(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private fun derToRaw(der: ByteArray): ByteArray {
        var cursor = 2
        fun readInteger(): ByteArray {
            require(der[cursor++].toInt() == 2)
            val length = der[cursor++].toInt() and 0xff
            val value = der.copyOfRange(cursor, cursor + length).dropWhile { it == 0.toByte() }.toByteArray()
            cursor += length
            require(value.size <= 32)
            return ByteArray(32 - value.size) + value
        }
        return readInteger() + readInteger()
    }
}
