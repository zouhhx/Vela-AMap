package com.zouhu.speedlimit.data.map.baidu

import kotlinx.serialization.Serializable

@Serializable
data class BaiduResponse(
    val status: Int = -1,
    val message: String = "",
    val result: BaiduResult? = null,
)

@Serializable
data class BaiduResult(
    val total: Int = 0,
    val routes: List<BaiduRoute> = emptyList(),
)

@Serializable
data class BaiduRoute(
    val route_id: String = "",
    val data_version: String = "",
    val distance: Int = 0,
    val linkids: String = "",
    val camera_list: List<BaiduCamera> = emptyList(),
    val lane_info: List<BaiduLaneInfo> = emptyList(),
    val steps: List<BaiduStep> = emptyList(),
)

@Serializable
data class BaiduStep(
    val distance: Int = 0,
    val guidance: BaiduGuidance? = null,
)

@Serializable
data class BaiduGuidance(
    val visual_instructions: List<BaiduVisualInstruction> = emptyList(),
)

@Serializable
data class BaiduVisualInstruction(
    val distance_to_origin: Int = 0,
    val linkid: Long = 0,
    val position: String = "",
    val lane_info: List<BaiduLaneInfo> = emptyList(),
)

@Serializable
data class BaiduCamera(
    val type: Int = 0,
    val priority: Int = 0,
    val position: String = "",
    val linkid: Long = 0,
    val offset: Int = 0,
    val speed_limit: Int? = null,
)

@Serializable
data class BaiduLaneInfo(
    val distance_to_gdpt: Int = 0,
    val linkid: Long = 0,
    val position: String = "",
    val hide_distance_to_gdpt: Int = 0,
    val hide_linkid: Long = 0,
    val hide_position: String = "",
    val lanes: List<BaiduLane> = emptyList(),
)

@Serializable
data class BaiduLane(
    val direction: List<Int> = emptyList(),
    val direction_highlight: List<BaiduLaneDirectionHighlight> = emptyList(),
)

@Serializable
data class BaiduLaneDirectionHighlight(
    val direction: Int = 0,
    val highlight: Boolean = false,
)