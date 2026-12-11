package com.zouhu.speedlimit.data.nav

import org.junit.Assert.assertNotNull
import org.junit.Test

/** Verifies the all-in-one AMap bundle (`navi-3dmap-location-search`) classes are on classpath. */
class AmapSdkDependencyTest {
    @Test
    fun `amap 3d map and privacy classes are present`() {
        assertNotNull(Class.forName("com.amap.api.maps.TextureMapView"))
        assertNotNull(Class.forName("com.amap.api.maps.MapsInitializer"))
    }

    @Test
    fun `amap navi and aimless mode classes are present`() {
        assertNotNull(Class.forName("com.amap.api.navi.AMapNavi"))
        assertNotNull(Class.forName("com.amap.api.navi.AimlessModeListener"))
        assertNotNull(Class.forName("com.amap.api.navi.model.AMapLaneInfo"))
    }

    @Test
    fun `amap search v2 classes are present`() {
        assertNotNull(Class.forName("com.amap.api.services.poisearch.PoiSearchV2"))
        assertNotNull(Class.forName("com.amap.api.services.help.Inputtips"))
        assertNotNull(Class.forName("com.amap.api.services.core.ServiceSettings"))
    }
}
