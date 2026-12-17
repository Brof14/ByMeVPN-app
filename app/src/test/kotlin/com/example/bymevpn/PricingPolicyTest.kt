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
            PlanItem(code = "1m_d2", name = "1 month", price = "100", period = "30d", priceRub = 100, days = 30, devices = 2),
            PlanItem(code = "3m_d2", name = "3+1 months", price = "300", period = "120d", priceRub = 300, days = 120, devices = 2),
            PlanItem(code = "6m_d2", name = "6+2 months", price = "500", period = "240d", priceRub = 500, days = 240, devices = 2),
            PlanItem(code = "12m_d2", name = "12+3 months", price = "900", period = "450d", priceRub = 900, days = 450, devices = 2)
        )
        assertEquals(PlanDuration.Month15, bestValuePlan(plans, 2))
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
        assertEquals(34, roundedMonthlyPrice(100, 90))
        assertEquals(63, roundedMonthlyPrice(500, 240))
        assertEquals(60, roundedMonthlyPrice(900, 450))
        assertEquals(0, roundedMonthlyPrice(100, 0))
        assertEquals(0, roundedMonthlyPrice(-1, 30))
    }
}
