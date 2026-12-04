package com.aodvreme

import com.aodvreme.Fighter.Aura
import com.aodvreme.Fighter.Form
import com.aodvreme.Fighter.Pose
import com.aodvreme.Fighter.Spec
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.DeflaterOutputStream

/** Pravi sliku pregleda svih faza: app/build/fighter-preview.png (redovi odozgo: vidi listu ispod). */
class FighterPreviewTest {
    @Test fun renderPreviewSheet() {
        val rows: List<List<Spec>> = listOf(
            // ulazak / stav
            listOf(Spec(Pose.STANCE, Form.BASE, 0, streak = 0.6f, hidden = true), Spec(Pose.STANCE, Form.BASE, 1, scan = true),
                Spec(Pose.STANCE, Form.BASE, 2), Spec(Pose.STANCE, Form.BASE, 3, bob = 1)),
            listOf(0, 1, 2, 3).map { Spec(Pose.CHARGE, Form.BASE, it, Aura.FLAME) },
            listOf(0, 1, 2, 3).map { Spec(Pose.CHARGE, Form.GOLD, it, Aura.FLAME) },
            listOf(0, 1, 2, 3).map { Spec(Pose.CHARGE, Form.GOLD2, it, Aura.FLAME) },
            listOf(0, 1, 2, 3).map { Spec(Pose.CHARGE, Form.GOLD3, it, Aura.FLAME) },
            listOf(0, 1, 2, 3).map { Spec(Pose.CHARGE, Form.BLUE, it, Aura.FLAME) },
            listOf(0, 1, 2, 3).map { Spec(Pose.LEVITATE, Form.SILVER, it, Aura.CALM, bob = if (it % 4 < 2) 0 else -1) },
            // transformacija
            listOf(Spec(Pose.CHARGE, Form.BASE, 0, Aura.FLAME, white = true, ring = 0.1f), Spec(Pose.CHARGE, Form.GOLD, 1, Aura.FLAME, white = true, ring = 0.4f),
                Spec(Pose.CHARGE, Form.GOLD, 2, Aura.FLAME, ring = 0.7f), Spec(Pose.CHARGE, Form.GOLD, 3, Aura.FLAME)),
            // teleport
            listOf(Spec(Pose.STANCE, Form.GOLD2, 0), Spec(Pose.STANCE, Form.GOLD2, 1, scan = true, afterimage = 3),
                Spec(Pose.STANCE, Form.GOLD2, 2, scan = true, afterimage = -5), Spec(Pose.STANCE, Form.GOLD2, 3, streak = 1f, hidden = true)),
        )
        val scale = 3; val pad = 4
        val cw = Fighter.W * scale + pad * 2; val ch = Fighter.H * scale + pad * 2
        val w = cw * 4; val h = ch * rows.size
        val img = IntArray(w * h) { 0xFF000000.toInt() }
        rows.forEachIndexed { ri, specs ->
            for (x in 0 until w) img[(ri * ch) * w + x] = 0xFF303030.toInt()
            specs.forEachIndexed { ci, spec ->
                val px = Fighter.render(spec)
                val ox = ci * cw + pad; val oy = ri * ch + pad
                for (y in 0 until Fighter.H) for (x in 0 until Fighter.W) {
                    val c = px[y * Fighter.W + x]
                    if (c != 0) for (dy in 0 until scale) for (dx in 0 until scale) img[(oy + y * scale + dy) * w + ox + x * scale + dx] = c
                }
            }
        }
        val f = File("build/fighter-preview.png"); f.parentFile.mkdirs()
        f.writeBytes(png(img, w, h))
    }

    private fun png(px: IntArray, w: Int, h: Int): ByteArray {
        val raw = ByteArrayOutputStream()
        DeflaterOutputStream(raw).use { z ->
            for (y in 0 until h) {
                z.write(0)
                for (x in 0 until w) { val c = px[y * w + x]; z.write(c shr 16 and 0xFF); z.write(c shr 8 and 0xFF); z.write(c and 0xFF) }
            }
        }
        val out = ByteArrayOutputStream(); val d = DataOutputStream(out)
        d.write(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10))
        fun chunk(type: String, data: ByteArray) {
            d.writeInt(data.size); val t = type.toByteArray(); d.write(t); d.write(data)
            val crc = CRC32(); crc.update(t); crc.update(data); d.writeInt(crc.value.toInt())
        }
        val ihdr = ByteArrayOutputStream(); DataOutputStream(ihdr).apply { writeInt(w); writeInt(h); write(8); write(2); write(0); write(0); write(0) }
        chunk("IHDR", ihdr.toByteArray()); chunk("IDAT", raw.toByteArray()); chunk("IEND", ByteArray(0))
        return out.toByteArray()
    }
}
