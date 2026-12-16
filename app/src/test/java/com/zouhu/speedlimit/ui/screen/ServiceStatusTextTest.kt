package com.zouhu.speedlimit.ui.screen

import com.zouhu.speedlimit.data.service.ServiceHealth
import com.zouhu.speedlimit.data.service.ServiceStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure helpers that turn the bounded `ServiceHealth` enum into user-facing text
 * for Velora AMap's Settings status dot and Data Services page.
 */
class ServiceStatusTextTest {

    private fun ui(
        cruise: ServiceHealth = ServiceHealth.ACTIVE,
        mapAkConfigured: Boolean = true,
    ) = SettingsUi(
        mapAkConfigured = mapAkConfigured,
        serviceStatus = ServiceStatus(cruise = cruise),
    )

    @Test
    fun `active cruise reads as healthy`() {
        assertEquals("数据服务正常", serviceSummaryDescription(ui()))
    }

    @Test
    fun `missing amap key is reported before per-service state`() {
        val text = serviceSummaryDescription(
            ui(mapAkConfigured = false, cruise = ServiceHealth.ACTIVE),
        )
        assertEquals("数据服务异常：高德 Android Key 未配置", text)
    }

    @Test
    fun `expired, quota, unavailable, connecting, and idle map to distinct descriptions`() {
        assertEquals("数据服务异常：未开通或已过期", serviceSummaryDescription(ui(ServiceHealth.EXPIRED)))
        assertEquals("数据服务异常：配额已用尽", serviceSummaryDescription(ui(ServiceHealth.QUOTA)))
        assertEquals("数据服务异常：暂不可用", serviceSummaryDescription(ui(ServiceHealth.UNAVAILABLE)))
        assertEquals("数据服务连接中", serviceSummaryDescription(ui(ServiceHealth.CONNECTING)))
        assertEquals("数据服务未连接", serviceSummaryDescription(ui(ServiceHealth.IDLE)))
        assertEquals("数据服务未连接", serviceSummaryDescription(ui(ServiceHealth.UNCONFIGURED)))
    }

    @Test
    fun `advice is actionable for every failing state`() {
        listOf(
            ServiceHealth.IDLE,
            ServiceHealth.UNCONFIGURED,
            ServiceHealth.EXPIRED,
            ServiceHealth.QUOTA,
            ServiceHealth.UNAVAILABLE,
        ).forEach { health ->
            val advice = serviceAdvice(health)
            assertTrue("$health should have advice", !advice.isNullOrBlank())
        }
    }

    @Test
    fun `advice is omitted for states that need no user action`() {
        assertNull(serviceAdvice(ServiceHealth.ACTIVE))
        assertNull(serviceAdvice(ServiceHealth.CONNECTING))
    }

    @Test
    fun `every health value is covered by advice`() {
        ServiceHealth.entries.forEach { health ->
            serviceAdvice(health)
        }
    }
}
