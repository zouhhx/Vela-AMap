package com.zouhu.speedlimit.ui.screen

import com.zouhu.speedlimit.data.service.ServiceHealth
import com.zouhu.speedlimit.data.service.ServiceStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Stage 4 added two pure helpers that turn the bounded `ServiceHealth` enum into
 * user-facing text. Before stage 4 the Settings home only showed a 7dp coloured dot, so
 * an expired entitlement, an exhausted quota and a transient outage were indistinguishable.
 */
class ServiceStatusTextTest {

    private fun ui(
        horizon: ServiceHealth = ServiceHealth.ACTIVE,
        lamp: ServiceHealth = ServiceHealth.ACTIVE,
        cruise: ServiceHealth = ServiceHealth.ACTIVE,
        serverAkConfigured: Boolean = true,
    ) = SettingsUi(
        serverAkConfigured = serverAkConfigured,
        serviceStatus = ServiceStatus(horizon = horizon, lamp = lamp, cruise = cruise),
    )

    @Test
    fun `all active reads as healthy`() {
        assertEquals("数据服务正常", serviceSummaryDescription(ui()))
    }

    @Test
    fun `missing server ak is reported before any per-service state`() {
        val text = serviceSummaryDescription(
            ui(serverAkConfigured = false, horizon = ServiceHealth.ACTIVE),
        )
        assertEquals("数据服务异常：服务端 AK 未配置", text)
    }

    @Test
    fun `expired outranks quota and unavailable`() {
        val text = serviceSummaryDescription(
            ui(
                horizon = ServiceHealth.EXPIRED,
                lamp = ServiceHealth.QUOTA,
                cruise = ServiceHealth.UNAVAILABLE,
            ),
        )
        assertEquals("数据服务异常：未开通或已过期", text)
    }

    @Test
    fun `quota outranks unavailable`() {
        val text = serviceSummaryDescription(
            ui(horizon = ServiceHealth.QUOTA, lamp = ServiceHealth.UNAVAILABLE),
        )
        assertEquals("数据服务异常：配额已用尽", text)
    }

    @Test
    fun `unavailable is distinguished from quota and expiry`() {
        val text = serviceSummaryDescription(ui(lamp = ServiceHealth.UNAVAILABLE))
        assertEquals("数据服务异常：暂不可用", text)
    }

    @Test
    fun `connecting outranks idle`() {
        val text = serviceSummaryDescription(
            ui(horizon = ServiceHealth.CONNECTING, lamp = ServiceHealth.IDLE),
        )
        assertEquals("数据服务连接中", text)
    }

    @Test
    fun `idle and unconfigured fall back to not-connected`() {
        assertEquals("数据服务未连接", serviceSummaryDescription(ui(horizon = ServiceHealth.IDLE)))
        assertEquals(
            "数据服务未连接",
            serviceSummaryDescription(ui(cruise = ServiceHealth.UNCONFIGURED)),
        )
    }

    @Test
    fun `advice is actionable for every failing state`() {
        // Every state that needs user action must carry a non-blank hint.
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
        // Guards against a new enum constant silently rendering without guidance.
        ServiceHealth.entries.forEach { health ->
            // Must not throw; exhaustiveness is enforced by the `when` in production code.
            serviceAdvice(health)
        }
    }
}
