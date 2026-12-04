package com.aodvreme

import com.aodvreme.ChargeDirector.Phase
import com.aodvreme.Fighter.Form
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChargeDirectorTest {
    private fun run(d: ChargeDirector, from: Long, to: Long, plugged: Boolean, level: Int): Long {
        var t = from
        while (t <= to) { d.update(t, plugged, level); t += 90 }
        return t
    }

    @Test fun fullFlow() {
        val d = ChargeDirector()
        d.update(0, false, 10); assertEquals(Phase.HIDDEN, d.phase)
        d.update(100, true, 10); assertEquals(Phase.ENTER, d.phase)
        var t = run(d, 100, 1500, true, 10); assertEquals(Phase.STANCE, d.phase)
        t = run(d, t, 4000, true, 10); assertEquals(Phase.CHARGE, d.phase)
        assertEquals(Form.BASE, d.spec(t)!!.form)
        t = run(d, t, t + 300, true, 35); assertEquals(Phase.TRANSFORM, d.phase)
        t = run(d, t, t + 1500, true, 35); assertEquals(Phase.CHARGE, d.phase)
        assertEquals(Form.GOLD, d.spec(t)!!.form)
        for ((lvl, form) in listOf(55 to Form.GOLD2, 75 to Form.GOLD3, 95 to Form.BLUE)) {
            t = run(d, t, t + 1500, true, lvl)
            assertEquals(form, d.spec(t)!!.form)
        }
        t = run(d, t, t + 1500, true, 100); assertEquals(Phase.FULL, d.phase)
        assertEquals(Fighter.Pose.LEVITATE, d.spec(t)!!.pose)
        d.update(t, false, 100); assertEquals(Phase.EXIT, d.phase)
        t = run(d, t, t + 2200, false, 100); assertEquals(Phase.HIDDEN, d.phase)
        assertNull(d.spec(t))
    }

    @Test fun plugInAtHighLevelTransformsAfterStance() {
        val d = ChargeDirector()
        d.update(0, true, 80)
        val t = run(d, 0, 3500, true, 80)
        assertTrue(d.phase == Phase.TRANSFORM || d.phase == Phase.CHARGE)
        val t2 = run(d, t, t + 1500, true, 80)
        assertEquals(Form.GOLD3, d.spec(t2)!!.form)
    }
}
