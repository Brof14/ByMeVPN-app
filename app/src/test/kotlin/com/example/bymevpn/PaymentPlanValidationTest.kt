package com.example.bymevpn

import com.example.bymevpn.data.api.PlanItem
import com.example.bymevpn.data.api.DeviceItem
import com.example.bymevpn.data.api.ApiJsonParsers
import com.example.bymevpn.screens.PlanDuration
import com.example.bymevpn.screens.filterPlansByDeviceCount
import com.example.bymevpn.screens.matchesConfirmedPlan
import com.example.bymevpn.screens.visibleDeviceCount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentPlanValidationTest {
    @Test
    fun deviceCounterOnlyIncludesServerListedDevices() {
        assertEquals(0, visibleDeviceCount(emptyList()))
        assertEquals(1, visibleDeviceCount(listOf(DeviceItem("phone", "Pixel", "Android", "now", isCurrent = true))))
        assertEquals(1, visibleDeviceCount(listOf(DeviceItem("tablet", "Tablet", "Android", "now"))))
        assertEquals(2, visibleDeviceCount(listOf(
            DeviceItem("phone", "Pixel", "Android", "now", isCurrent = true),
            DeviceItem("tablet", "Tablet", "Android", "now")
        )))
    }

    @Test
    fun subscriptionDeviceLimitUsesServerFieldOrTierBoundPlanCode() {
        assertEquals(5, ApiJsonParsers.parseSubscriptionStatus(org.json.JSONObject("{\"plan_code\":\"12m_d5\"}")).maxDevices)
        assertEquals(10, ApiJsonParsers.parseSubscriptionStatus(org.json.JSONObject("{\"plan_code\":\"1m_d10\"}")).maxDevices)
        assertEquals(2, ApiJsonParsers.parseSubscriptionStatus(org.json.JSONObject("{\"plan_code\":\"3m_d5\",\"max_devices\":2}")).maxDevices)
        assertEquals(0, ApiJsonParsers.parseSubscriptionStatus(org.json.JSONObject("{\"plan_code\":\"year\"}")).maxDevices)
    }

    @Test
    fun paymentRequiresMatchingServerPlanAndDeviceCount() {
        val verified = PlanItem(
            code = "12m_d5", name = "12 months", price = "1379 ₽", period = "12 месяцев",
            priceRub = 1379, days = 360, devices = 5
        )
        assertTrue(PlanDuration.Month12.matchesConfirmedPlan(verified, 5))
        assertFalse(PlanDuration.Month12.matchesConfirmedPlan(verified, 10))
        assertFalse(PlanDuration.Month6.matchesConfirmedPlan(verified, 5))
        assertFalse(PlanDuration.Month12.matchesConfirmedPlan(verified.copy(days = 450), 5))
        assertFalse(PlanDuration.Month12.matchesConfirmedPlan(verified.copy(priceRub = 0), 5))
        assertFalse(PlanDuration.Month12.matchesConfirmedPlan(verified.copy(code = "unknown"), 5))
        assertFalse(PlanDuration.Month12.matchesConfirmedPlan(verified.copy(code = "12m_d10"), 5))
    }

    @Test
    fun planParserKeepsPricesVisibleButRequiresExplicitCheckoutCapability() {
        val disabled = ApiJsonParsers.parsePlans(org.json.JSONObject("""
            {"payment_enabled":false,"plans":[{"code":"12m_d5","name":"12 months","price_rub":1379,"days":360,"devices":5}]}
        """.trimIndent())).single()
        assertEquals(1379, disabled.priceRub)
        assertFalse(disabled.purchaseEnabled)
        assertTrue(PlanDuration.Month12.matchesConfirmedPlan(disabled, 5))

        val enabled = ApiJsonParsers.parsePlans(org.json.JSONObject("""
            {"payment_enabled":true,"plans":[{"code":"12m_d5","name":"12 months","price_rub":1379,"days":360,"devices":5}]}
        """.trimIndent())).single()
        assertTrue(enabled.purchaseEnabled)
        assertTrue(PlanDuration.Month12.matchesConfirmedPlan(enabled, 5))
    }

    @Test
    fun missingCheckoutCapabilityDefaultsToDisabled() {
        val plan = ApiJsonParsers.parsePlans(org.json.JSONObject("""
            {"plans":[{"code":"12m_d5","name":"12 months","price_rub":1379,"days":360,"devices":5}]}
        """.trimIndent())).single()
        assertEquals(1379, plan.priceRub)
        assertFalse(plan.purchaseEnabled)
    }

    @Test
    fun planParserMapsOnlyTheCurrentMonthDurations() {
        val plans = ApiJsonParsers.parsePlans(org.json.JSONObject("""
            {"plans":[
              {"code":"1m_d2","name":"1 month","price_rub":119,"days":30,"devices":2},
              {"code":"3m_d2","name":"3 months","price_rub":329,"days":90,"devices":2},
              {"code":"6m_d2","name":"6 months","price_rub":599,"days":180,"devices":2},
              {"code":"12m_d2","name":"12 months","price_rub":1079,"days":360,"devices":2}
            ]}
        """.trimIndent()))
        assertEquals(
            listOf("1 месяц", "3 месяца", "6 месяцев", "12 месяцев"),
            plans.map { it.period }
        )
        assertEquals(listOf(30, 90, 180, 360), plans.map { it.days })
    }

    @Test
    fun compactPaywallShowsOnlyTheSelectedDeviceTier() {
        val plans = ApiJsonParsers.parsePlans(org.json.JSONObject("""
            {"plans":[
              {"code":"1m_d2","name":"1 месяц","price_rub":119,"days":30,"devices":2},
              {"code":"1m_d5","name":"1 месяц","price_rub":149,"days":30,"devices":5},
              {"code":"1m_d10","name":"1 месяц","price_rub":249,"days":30,"devices":10}
            ]}
        """.trimIndent()))

        assertEquals(listOf("1m_d2"), filterPlansByDeviceCount(plans, 2).map { it.code })
        assertEquals(listOf("1m_d5"), filterPlansByDeviceCount(plans, 5).map { it.code })
        assertEquals(listOf("1m_d10"), filterPlansByDeviceCount(plans, 10).map { it.code })
    }
}
