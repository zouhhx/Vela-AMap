package com.zouhu.speedlimit.domain.model

enum class OverSpeedState { NORMAL, OVER, SEVERE, UNKNOWN }

enum class IntervalPhase { NONE, APPROACH, INSIDE }

enum class ConnectionStatus { OFFLINE, CONNECTING, ONLINE }

enum class CameraType {
    SPEED, MOBILE, INTERVAL, OTHER;

    val isSpeedEnforcement: Boolean get() = this != OTHER

    companion object {
        // 官方电子眼类型码：测速类才触发"测速必报"。
        // 经 carnavi:9.0.2 BNCameraInfo 字节码核对：53 为「禁行限行」（非测速），不纳入 SPEED。
        fun fromBaiduCode(code: Int): CameraType = when (code) {
            1, 40, 41, 58 -> SPEED        // 限速/可变限速/隐蔽限速/车道级测速
            26 -> MOBILE                  // 移动测速
            5, 9, 54, 55 -> INTERVAL      // 区间限速/区间测慢速 起终点
            else -> OTHER                 // 闯红灯/违章/压线/禁行限行(53)/公交/非机动车道等非测速
        }
    }
}

enum class LaneDirection {
    EMPTY, STRAIGHT, LEFT, RIGHT, UTURN, SLIGHT_LEFT, SLIGHT_RIGHT, BUS, VARIABLE, HOV, TIDAL;

    val isSpecial: Boolean
        get() = this == BUS || this == VARIABLE || this == HOV || this == TIDAL

    companion object {
        // 百度巡航 API direction / direction_highlight 官方与实测码表：
        // 0=空, 1=直行, 2=右转, 3=掉头, 4=左转, 5=公交, 6=可变, 7=HOV, 8=潮汐。
        fun fromBaiduCode(code: Int): LaneDirection = when (code) {
            0 -> EMPTY
            1 -> STRAIGHT
            2 -> RIGHT
            3 -> UTURN
            4 -> LEFT
            5 -> BUS
            6 -> VARIABLE
            7 -> HOV
            8 -> TIDAL
            else -> EMPTY
        }
    }
}