package com.example.bymevpn

import com.example.bymevpn.data.api.PlanItem
import com.example.bymevpn.data.payment.roundedMonthlyPrice
import com.example.bymevpn.screens.PlanDuration
import com.example.bymevpn.screens.bestValuePlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PricingPolicyTest {
    @Test
    fun bestValueRequiresCompleteServerConfirmedCatalog() {
        val plans = listOf(
            PlanItem(code = "1m_d2", name = "1 month", price = "119", period = "30d", priceRub = 119, days = 30, devices = 2),
            PlanItem(code = "3m_d2", name = "3 months", price = "329", period = "90d", priceRub = 329, days = 90, devices = 2),
            PlanItem(code = "6m_d2", name = "6 months", price = "599", period = "180d", priceRub = 599, days = 180, devices = 2),
            PlanItem(code = "12m_d2", name = "12 months", price = "1079", period = "360d", priceRub = 1079, days = 360, devices = 2)
        )
        assertEquals(PlanDuration.Month12, bestValuePlan(plans, 2))
        assertNull(bestValuePlan(plans.dropLast(1), 2))
    }

    @Test
    fun catalogUsesTheBotPricesForEveryDeviceTier() {
        val expected = mapOf(
            2 to listOf(119, 329, 599, 1079),
            5 to listOf(149, 419, 769, 1379),
            10 to listOf(249, 699, 1299, 2299)
        )
        val durations = PlanDuration.values().toList()
        assertEquals(listOf(30, 90, 180, 360), durations.map { it.totalDays })

        expected.forEach { (devices, prices) ->
            val plans = durations.mapIndexed { index, duration ->
                val code = when (duration) {
                    PlanDuration.Month1 -> "1m"
                    PlanDuration.Month3 -> "3m"
                    PlanDuration.Month6 -> "6m"
                    PlanDuration.Month12 -> "12m"
                }
                PlanItem(
                    code = "\${code}_d\${devices}",
                    name = duration.title,
                    price = "\${prices[index]} ₽",
                    period = "\${duration.totalDays}d",
                    priceRub = prices[index],
                    days = duration.totalDays,
                    devices = devices
                )
            }
            assertEquals(prices, plans.map { it.priceRub })
            assertEquals(PlanDuration.Month12, bestValuePlan(plans, devices))
        }
    }

    @Test
    fun monthlyPriceUsesExactTermAndRoundsUpConsistently() {
        assertEquals(110, roundedMonthlyPrice(329, 90))
        assertEquals(100, roundedMonthlyPrice(599, 180))
        assertEquals(90, roundedMonthlyPrice(1079, 360))
        assertEquals(0, roundedMonthlyPrice(100, 0))
        assertEquals(0, roundedMonthlyPrice(-1, 30))
    }
}
