package com.zouhu.speedlimit.data.tts

import com.zouhu.speedlimit.domain.model.NavManeuver
import com.zouhu.speedlimit.domain.model.NavTurn
import com.zouhu.speedlimit.domain.model.NavUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** VA-F03 / Q-27: instruction cues are produced outside Compose and deduped by node. */
class NavVoiceTextTest {

    @Test
    fun `arrival wins over a stale turn`() {
        val nav = NavUiState().copy(
            arrived = true,
            turn = NavTurn(120, "仙林大道", NavManeuver.RIGHT),
        )
        val cue = navVoiceCue(nav)
        assertEquals("已到达目的地", cue?.text)
        assertEquals(NavVoicePriority.CRITICAL, cue?.priority)
    }

    @Test
    fun `arrival maneuver says destination without enter`() {
        val withRoad = navVoiceCue(
            NavUiState().copy(turn = NavTurn(90, "目的地", NavManeuver.ARRIVE)),
        )
        assertEquals("前方90米，到达目的地", withRoad?.text)
        assertEquals("turn|ARRIVE|目的地|200", withRoad?.key)
        assertEquals(NavVoicePriority.URGENT, withRoad?.priority)

        val withoutRoad = navVoiceCue(
            NavUiState().copy(turn = NavTurn(40, "", NavManeuver.ARRIVE)),
        )
        assertEquals("前方50米，到达目的地", withoutRoad?.text)
        assertEquals("turn|ARRIVE|目的地|50", withoutRoad?.key)
    }

    @Test
    fun `reroute is spoken without distances`() {
        val cue = navVoiceCue(NavUiState().copy(reroute = true))
        assertEquals("偏航，正在重新规划路线", cue?.text)
        assertEquals(NavVoicePriority.CRITICAL, cue?.priority)
    }

    @Test
    fun `turn uses the fixed distance node`() {
        val nav = NavUiState().copy(turn = NavTurn(480, "仙林大道", NavManeuver.RIGHT))
        val cue = navVoiceCue(nav)
        assertEquals("前方500米，右转进入仙林大道", cue?.text)
        assertEquals("turn|RIGHT|仙林大道|500", cue?.key)
        assertEquals("turn|RIGHT|仙林大道", cue?.turnKey)
        assertEquals(500, cue?.nodeM)
        assertEquals(480, cue?.distanceM)
        assertEquals(NavVoicePriority.NORMAL, cue?.priority)
    }

    @Test
    fun `distance bands use wide 1000 500 200 50 spacing and round true distance below 500m`() {
        assertEquals("前方1000米，右转进入仙林大道", navVoiceCue(NavUiState().copy(turn = NavTurn(999, "仙林大道", NavManeuver.RIGHT)))?.text)
        assertEquals("前方500米，右转进入仙林大道", navVoiceCue(NavUiState().copy(turn = NavTurn(500, "仙林大道", NavManeuver.RIGHT)))?.text)
        // 225..500 m rounds to nearest 50 m instead of over-reporting 500/300 m.
        val at314 = navVoiceCue(NavUiState().copy(turn = NavTurn(314, "仙林大道", NavManeuver.RIGHT)))
        assertEquals("前方300米，右转进入仙林大道", at314?.text)
        assertEquals("turn|RIGHT|仙林大道|500", at314?.key)
        val at244 = navVoiceCue(NavUiState().copy(turn = NavTurn(244, "仙林大道", NavManeuver.RIGHT)))
        assertEquals("前方250米，右转进入仙林大道", at244?.text)
        assertEquals("turn|RIGHT|仙林大道|500", at244?.key)
        // 200..224 m folds into the 200 m bucket so starting at 215 m does not double-announce at 199 m.
        val at215 = navVoiceCue(NavUiState().copy(turn = NavTurn(215, "仙林大道", NavManeuver.RIGHT)))
        val at199 = navVoiceCue(NavUiState().copy(turn = NavTurn(199, "仙林大道", NavManeuver.RIGHT)))
        assertEquals("前方200米，右转进入仙林大道", at215?.text)
        assertEquals("前方200米，右转进入仙林大道", at199?.text)
        assertEquals(at215?.key, at199?.key)
        // 100..199 m rounds to nearest 50 m within the 200 m bucket.
        val at133 = navVoiceCue(NavUiState().copy(turn = NavTurn(133, "仙林大道", NavManeuver.RIGHT)))
        assertEquals("前方150米，右转进入仙林大道", at133?.text)
        assertEquals("turn|RIGHT|仙林大道|200", at133?.key)
        // 65..99 m rounds to nearest 10 m within the 200 m bucket.
        val at99 = navVoiceCue(NavUiState().copy(turn = NavTurn(99, "仙林大道", NavManeuver.RIGHT)))
        val at65 = navVoiceCue(NavUiState().copy(turn = NavTurn(65, "仙林大道", NavManeuver.RIGHT)))
        assertEquals("前方100米，右转进入仙林大道", at99?.text)
        assertEquals("前方70米，右转进入仙林大道", at65?.text)
        assertEquals("turn|RIGHT|仙林大道|200", at99?.key)
        assertEquals("turn|RIGHT|仙林大道|200", at65?.key)
        // 51..64 m folds into the 50 m bucket so 51 m speaks 50 m once and never double-announces.
        val at64 = navVoiceCue(NavUiState().copy(turn = NavTurn(64, "仙林大道", NavManeuver.RIGHT)))
        val at51 = navVoiceCue(NavUiState().copy(turn = NavTurn(51, "仙林大道", NavManeuver.RIGHT)))
        val at45 = navVoiceCue(NavUiState().copy(turn = NavTurn(45, "仙林大道", NavManeuver.RIGHT)))
        assertEquals("前方50米，右转进入仙林大道", at64?.text)
        assertEquals("前方50米，右转进入仙林大道", at51?.text)
        assertEquals("前方50米，右转进入仙林大道", at45?.text)
        assertEquals("turn|RIGHT|仙林大道|50", at64?.key)
        assertEquals(at64?.key, at51?.key)
        assertEquals(at51?.key, at45?.key)
    }

    @Test
    fun `starting above 500m announces rounded true distance and dedupes within band`() {
        val at620 = navVoiceCue(NavUiState().copy(turn = NavTurn(620, "鸿雁路", NavManeuver.RIGHT)))
        val at680 = navVoiceCue(NavUiState().copy(turn = NavTurn(680, "鸿雁路", NavManeuver.RIGHT)))
        val at840 = navVoiceCue(NavUiState().copy(turn = NavTurn(840, "鸿雁路", NavManeuver.RIGHT)))
        val at520 = navVoiceCue(NavUiState().copy(turn = NavTurn(520, "鸿雁路", NavManeuver.RIGHT)))
        val at495 = navVoiceCue(NavUiState().copy(turn = NavTurn(495, "鸿雁路", NavManeuver.RIGHT)))

        assertEquals("前方600米，右转进入鸿雁路", at620?.text)
        assertEquals("前方700米，右转进入鸿雁路", at680?.text)
        assertEquals("前方800米，右转进入鸿雁路", at840?.text)
        // All distances in 550..1000 m share the 1000-node dedupe key so continuous driving
        // does not repeat until the 500 m node.
        assertEquals(at680?.key, at620?.key)
        assertEquals(at840?.key, at620?.key)
        // 501..549 m folds into the 500 m node so 520 m -> 495 m never double-announces.
        assertEquals("前方500米，右转进入鸿雁路", at520?.text)
        assertEquals(at495?.key, at520?.key)
    }

    @Test
    fun `distance changes inside one node share the same dedupe key`() {
        val a = navVoiceCue(NavUiState().copy(turn = NavTurn(480, "仙林大道", NavManeuver.RIGHT)))
        val b = navVoiceCue(NavUiState().copy(turn = NavTurn(430, "仙林大道", NavManeuver.RIGHT)))
        assertEquals(a?.key, b?.key)
    }

    @Test
    fun `far turn is silent until the first node`() {
        assertNull(navVoiceCue(NavUiState().copy(turn = NavTurn(5_000, "仙林大道", NavManeuver.RIGHT))))
    }

    @Test
    fun `idle state has nothing to say`() {
        assertNull(navVoiceCue(NavUiState()))
    }

    @Test
    fun `maneuver words match the existing UI wording`() {
        assertEquals("左转", maneuverText(NavManeuver.LEFT))
        assertEquals("稍向右转", maneuverText(NavManeuver.SLIGHT_RIGHT))
        assertEquals("进入环岛", maneuverText(NavManeuver.ROUNDABOUT))
        assertEquals("到达", maneuverText(NavManeuver.ARRIVE))
        assertEquals("直行", maneuverText(NavManeuver.STRAIGHT))
    }
}
