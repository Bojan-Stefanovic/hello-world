package com.aodvreme

import com.aodvreme.ChargeDirector.Form
import com.aodvreme.ChargeDirector.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class ChargeDirectorTest {
    private fun run(d: ChargeDirector, from: Long, to: Long, plugged: Boolean, level: Int, seen: MutableSet<String>? = null): Long {
        var t = from
        while (t <= to) {
            d.update(t, plugged, level)
            d.shot(t)?.let { seen?.add(it.seq); assertTrue("sličica postoji: $it", it.index < Sprites.COUNT.getValue(it.seq)) }
            t += 90
        }
        return t
    }

    @Test fun fullFlow() {
        val d = ChargeDirector()
        val seen = HashSet<String>()
        d.update(0, false, 10); assertEquals(Phase.HIDDEN, d.phase)
        d.update(100, true, 10); assertEquals(Phase.ENTER, d.phase)
        var t = run(d, 100, 1300, true, 10, seen); assertEquals(Phase.STANCE, d.phase)
        t = run(d, t, 4000, true, 10, seen); assertEquals(Phase.CHARGE, d.phase)
        assertEquals("base", d.shot(t)!!.seq)
        t = run(d, t, t + 300, true, 35, seen); assertEquals(Phase.TRANSFORM, d.phase)
        t = run(d, t, t + 1500, true, 35, seen); assertEquals(Phase.CHARGE, d.phase)
        assertEquals(Form.GOLD, d.form)
        for ((lvl, form) in listOf(55 to Form.GOLD2, 75 to Form.GOLD3, 95 to Form.BLUE)) {
            t = run(d, t, t + 1500, true, lvl, seen)
            assertEquals(form, d.form)
            assertEquals(form.loop, d.shot(t)!!.seq)
        }
        t = run(d, t, t + 1500, true, 100, seen); assertEquals(Phase.FULL, d.phase)
        assertEquals("silver", d.shot(t)!!.seq)
        d.update(t, false, 100); assertEquals(Phase.EXIT, d.phase)
        t = run(d, t, t + 1700, false, 100, seen); assertEquals(Phase.HIDDEN, d.phase)
        assertNull(d.shot(t))
        assertEquals("korišćene su sve sekvence", Sprites.COUNT.keys, seen)
    }

    @Test fun plugInAtHighLevelGoesThroughEveryForm() {
        val d = ChargeDirector()
        val seen = HashSet<String>()
        d.update(0, true, 80)
        val t = run(d, 0, 10000, true, 80, seen)
        assertEquals(Form.GOLD3, d.form)
        assertEquals(Phase.CHARGE, d.phase)
        assertTrue(seen.containsAll(listOf("t_gold", "t_gold2", "t_gold3")))
        // odlazak iz više forme: smiri se (bljesak), pa teleport
        d.update(t, false, 80); val t2 = run(d, t, t + 1700, false, 80); assertEquals(Phase.HIDDEN, d.phase)
        assertNull(d.shot(t2))
    }

    @Test fun everySpriteFileExists() {
        // sličice nisu u javnom repozitorijumu (pravi ih tools/slice_sprites.py); bez njih se test preskače
        assumeTrue(File("src/main/assets/fighter").isDirectory)
        for ((seq, n) in Sprites.COUNT) for (i in 0 until n)
            assertTrue("$seq-$i", File("src/main/assets/fighter/${seq}_$i.png").exists())
    }
}
