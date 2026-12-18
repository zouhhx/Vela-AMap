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
        assertEquals("已到达目的地", navVoiceCue(nav)?.text)
    }

    @Test
    fun `arrival maneuver says destination without enter`() {
        val withRoad = navVoiceCue(
            NavUiState().copy(turn = NavTurn(90, "目的地", NavManeuver.ARRIVE)),
        )
        assertEquals("前方100米，到达目的地", withRoad?.text)
        assertEquals("turn|ARRIVE|目的地|100", withRoad?.key)

        val withoutRoad = navVoiceCue(
            NavUiState().copy(turn = NavTurn(40, "", NavManeuver.ARRIVE)),
        )
        assertEquals("前方50米，到达目的地", withoutRoad?.text)
    }

    @Test
    fun `reroute is spoken without distances`() {
        assertEquals("偏航，正在重新规划路线", navVoiceCue(NavUiState().copy(reroute = true))?.text)
    }

    @Test
    fun `turn uses the fixed distance node`() {
        val nav = NavUiState().copy(turn = NavTurn(480, "仙林大道", NavManeuver.RIGHT))
        val cue = navVoiceCue(nav)
        assertEquals("前方500米，右转进入仙林大道", cue?.text)
        assertEquals("turn|RIGHT|仙林大道|500", cue?.key)
    }

    @Test
    fun `distance thresholds bucket to upper boundary without shifting early`() {
        assertEquals("前方1000米，右转进入仙林大道", navVoiceCue(NavUiState().copy(turn = NavTurn(999, "仙林大道", NavManeuver.RIGHT)))?.text)
        assertEquals("前方500米，右转进入仙林大道", navVoiceCue(NavUiState().copy(turn = NavTurn(500, "仙林大道", NavManeuver.RIGHT)))?.text)
        assertEquals("前方300米，右转进入仙林大道", navVoiceCue(NavUiState().copy(turn = NavTurn(299, "仙林大道", NavManeuver.RIGHT)))?.text)
        assertEquals("前方100米，右转进入仙林大道", navVoiceCue(NavUiState().copy(turn = NavTurn(99, "仙林大道", NavManeuver.RIGHT)))?.text)
        assertEquals("前方50米，右转进入仙林大道", navVoiceCue(NavUiState().copy(turn = NavTurn(45, "仙林大道", NavManeuver.RIGHT)))?.text)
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
    fun `distance changes inside one node do not produce a new cue`() {
        val a = NavUiState().copy(turn = NavTurn(480, "仙林大道", NavManeuver.RIGHT))
        val b = NavUiState().copy(turn = NavTurn(430, "仙林大道", NavManeuver.RIGHT))
        assertEquals(navVoiceCue(a), navVoiceCue(b))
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
