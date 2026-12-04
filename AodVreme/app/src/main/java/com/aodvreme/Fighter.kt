package com.aodvreme

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin


/**
 * Originalni pixel-art borac za animaciju punjenja (sopstveni dizajn:
 * tamnoplavi kimono, crveni pojas, beli zavoji, kosa začešljana unazad sa jednim pramenom).
 * Crta se u čist IntArray (ARGB), bez Android zavisnosti – isti kod koristi i telefon i test koji pravi pregled.
 */
object Fighter {
    const val W = 64
    const val H = 88
    private const val OY = 12f   // pomeraj lika naniže (mesto za kosu i auru iznad)

    enum class Hair { SWEPT, SPIKED, FLAME }

    enum class Form(
        val hair: Hair, val hairBase: Int, val hairShadow: Int, val hairLight: Int,
        val auraOuter: Int, val auraCore: Int, val pupil: Int, val sparks: Int?,
    ) {
        BASE(Hair.SWEPT, 0xFF22222E.toInt(), 0xFF0E0E14.toInt(), 0xFF44445C.toInt(), 0xFF5C6275.toInt(), 0xFFDDE2EE.toInt(), 0xFF2B1B12.toInt(), null),
        GOLD(Hair.SPIKED, 0xFFFFD54A.toInt(), 0xFFD9961A.toInt(), 0xFFFFF4A8.toInt(), 0xFFA8780A.toInt(), 0xFFFFE066.toInt(), 0xFF1E8E7E.toInt(), null),
        GOLD2(Hair.SPIKED, 0xFFFFDC5C.toInt(), 0xFFE09A12.toInt(), 0xFFFFF8C8.toInt(), 0xFFC98F00.toInt(), 0xFFFFF0A0.toInt(), 0xFF1E8E7E.toInt(), 0xFF84E3F0.toInt()),
        GOLD3(Hair.FLAME, 0xFFFFE070.toInt(), 0xFFE58A00.toInt(), 0xFFFFFBDD.toInt(), 0xFFD86F00.toInt(), 0xFFFFE89A.toInt(), 0xFF1E8E7E.toInt(), 0xFFFFFFFF.toInt()),
        BLUE(Hair.SPIKED, 0xFF4FC3F7.toInt(), 0xFF1E73D2.toInt(), 0xFFC4ECFF.toInt(), 0xFF1257B0.toInt(), 0xFF8FD8FF.toInt(), 0xFF1565C0.toInt(), null),
        SILVER(Hair.SWEPT, 0xFFDCE2EC.toInt(), 0xFF9AA5B8.toInt(), 0xFFFFFFFF.toInt(), 0xFF8E99AD.toInt(), 0xFFE8EEF8.toInt(), 0xFF8E99AD.toInt(), null);

        companion object {
            fun forLevel(pct: Int) = when {
                pct >= 100 -> SILVER
                pct >= 90 -> BLUE
                pct >= 70 -> GOLD3
                pct >= 50 -> GOLD2
                pct >= 30 -> GOLD
                else -> BASE
            }
        }
    }

    enum class Pose { STANCE, CHARGE, LEVITATE }
    enum class Aura { NONE, FLAME, CALM }

    /** Šta se crta u jednoj sličici. */
    data class Spec(
        val pose: Pose,
        val form: Form,
        val tick: Int,
        val aura: Aura = Aura.NONE,
        val bob: Int = 0,
        val white: Boolean = false,          // bela silueta (bljesak transformacije)
        val ring: Float? = null,             // prsten udarnog talasa, 0..1
        val scan: Boolean = false,           // proređene linije (teleport)
        val afterimage: Int = 0,             // pomeraj senke (teleport)
        val streak: Float? = null,           // vertikalni zrak 0..1 (ulazak/izlazak)
        val hidden: Boolean = false,         // lik se ne crta
    )

    // ---------- materijali ----------
    private const val E = 0
    private const val SKIN = 1
    private const val GI = 2
    private const val SASH = 3
    private const val WRAP = 4
    private const val BOOT = 5
    private const val HAIR = 6
    private const val EYE = 7
    private const val PUPIL = 8
    private const val MOUTH = 9
    private const val LINE = 10
    private const val OUTLINE = 11

    private const val C_OUT = 0xFF140E1C.toInt()
    private val base = mapOf(
        SKIN to (0xFFF2C29A.toInt() to 0xFFC98C64.toInt()),
        GI to (0xFF27418A.toInt() to 0xFF172652.toInt()),
        SASH to (0xFFD32F2F.toInt() to 0xFF8E1B1B.toInt()),
        WRAP to (0xFFEFEFF2.toInt() to 0xFFB4B6C2.toInt()),
        BOOT to (0xFF3E2C22.toInt() to 0xFF241812.toInt()),
    )

    private class Buf {
        val m = IntArray(W * H)
        fun get(x: Int, y: Int) = if (x in 0 until W && y in 0 until H) m[y * W + x] else E
        fun set(x: Int, y: Int, v: Int) { if (x in 0 until W && y in 0 until H) m[y * W + x] = v }

        fun capsule(x0: Float, y0: Float, x1: Float, y1: Float, r: Float, v: Int) {
            val minX = (min(x0, x1) - r - 1).toInt(); val maxX = (max(x0, x1) + r + 1).toInt()
            val minY = (min(y0, y1) - r - 1).toInt(); val maxY = (max(y0, y1) + r + 1).toInt()
            val dx = x1 - x0; val dy = y1 - y0; val len2 = dx * dx + dy * dy
            for (y in minY..maxY) for (x in minX..maxX) {
                val px = x + 0.5f; val py = y + 0.5f
                val t = if (len2 == 0f) 0f else (((px - x0) * dx + (py - y0) * dy) / len2).coerceIn(0f, 1f)
                if (hypot(px - (x0 + t * dx), py - (y0 + t * dy)) <= r) set(x, y, v)
            }
        }

        fun ellipse(cx: Float, cy: Float, rx: Float, ry: Float, v: Int) {
            for (y in (cy - ry - 1).toInt()..(cy + ry + 1).toInt()) for (x in (cx - rx - 1).toInt()..(cx + rx + 1).toInt()) {
                val nx = (x + 0.5f - cx) / rx; val ny = (y + 0.5f - cy) / ry
                if (nx * nx + ny * ny <= 1f) set(x, y, v)
            }
        }

        fun poly(pts: List<Pair<Float, Float>>, v: Int) {
            val minY = pts.minOf { it.second }.toInt() - 1; val maxY = pts.maxOf { it.second }.toInt() + 1
            val minX = pts.minOf { it.first }.toInt() - 1; val maxX = pts.maxOf { it.first }.toInt() + 1
            for (y in minY..maxY) for (x in minX..maxX) {
                val px = x + 0.5f; val py = y + 0.5f
                var inside = false
                var j = pts.size - 1
                for (i in pts.indices) {
                    val (xi, yi) = pts[i]; val (xj, yj) = pts[j]
                    if ((yi > py) != (yj > py) && px < (xj - xi) * (py - yi) / (yj - yi) + xi) inside = !inside
                    j = i
                }
                if (inside) set(x, y, v)
            }
        }

        fun line(x0: Int, y0: Int, x1: Int, y1: Int, v: Int) {
            var x = x0; var y = y0
            val dx = abs(x1 - x0); val dy = -abs(y1 - y0)
            val sx = if (x0 < x1) 1 else -1; val sy = if (y0 < y1) 1 else -1
            var err = dx + dy
            while (true) {
                set(x, y, v)
                if (x == x1 && y == y1) break
                val e2 = 2 * err
                if (e2 >= dy) { err += dy; x += sx }
                if (e2 <= dx) { err += dx; y += sy }
            }
        }
    }

    private data class Skel(
        val head: Pair<Float, Float>,
        val shL: Pair<Float, Float>, val shR: Pair<Float, Float>,
        val elL: Pair<Float, Float>, val elR: Pair<Float, Float>,
        val fiL: Pair<Float, Float>, val fiR: Pair<Float, Float>,
        val hipL: Pair<Float, Float>, val hipR: Pair<Float, Float>,
        val knL: Pair<Float, Float>, val knR: Pair<Float, Float>,
        val ftL: Pair<Float, Float>, val ftR: Pair<Float, Float>,
        val face: Int, // 0 odlučan, 1 viče, 2 miran
    )

    private fun skel(pose: Pose, shake: Int, bob: Int): Skel {
        fun p(x: Number, y: Number, dy: Int = 0) = (x.toFloat() + 0f) to (y.toFloat() + OY + dy)
        return when (pose) {
            Pose.STANCE -> Skel(
                p(32, 16, bob), p(25, 27, bob), p(39, 27, bob),
                p(19, 36, bob), p(45, 36, bob), p(25, 28, bob), p(39, 28, bob),
                p(28, 43), p(36, 43), p(22, 53), p(42, 53), p(19, 64), p(45, 64), 0,
            )
            Pose.CHARGE -> Skel(
                p(32 + shake, 16), p(25 + shake, 27), p(39 + shake, 27),
                p(19 + shake, 37), p(45 + shake, 37), p(22 + shake, 46), p(42 + shake, 46),
                p(28, 43), p(36, 43), p(21, 53), p(43, 53), p(17, 64), p(47, 64), 1,
            )
            Pose.LEVITATE -> Skel(
                p(32, 16, bob), p(25, 27, bob), p(39, 27, bob),
                p(20, 36, bob), p(44, 36, bob), p(26, 31, bob), p(38, 31, bob),
                p(29, 43, bob), p(35, 43, bob), p(28, 53, bob), p(36, 53, bob), p(29, 62, bob), p(35, 62, bob), 2,
            )
        }
    }

    // ---------- crtanje lika ----------

    private fun drawBody(b: Buf, k: Skel, form: Form, tick: Int) {
        val (hx, hy) = k.head
        // noge (široke pantalone) i čizme
        for ((hip, kn, ft) in listOf(Triple(k.hipL, k.knL, k.ftL), Triple(k.hipR, k.knR, k.ftR))) {
            b.capsule(hip.first, hip.second, kn.first, kn.second, 3.8f, GI)
            val ankle = ft.first to ft.second - 3.5f
            b.capsule(kn.first, kn.second, ankle.first, ankle.second, 3.4f, GI)
            b.capsule(ankle.first, ankle.second + 0.5f, ft.first, ft.second, 2.6f, BOOT)
            val dir = if (ft.first < hx) -1f else 1f
            b.poly(listOf(ft.first - 2.5f to ft.second - 1f, ft.first + 2.5f to ft.second - 1f,
                ft.first + 2.5f + dir * 1.5f to ft.second + 1.5f, ft.first - 2.5f + dir * 1.5f to ft.second + 1.5f), BOOT)
        }
        // trup: kimono sa V izrezom
        val sy = k.shL.second
        b.poly(listOf(k.shL.first - 1f to sy - 1.5f, k.shR.first + 1f to sy - 1.5f, k.hipR.first + 2f to k.hipR.second, k.hipL.first - 2f to k.hipL.second), GI)
        b.poly(listOf(hx - 3.5f to sy - 1.5f, hx + 3.5f to sy - 1.5f, hx to sy + 6f), SKIN)
        // pojas sa krajevima
        b.poly(listOf(k.hipL.first - 2.3f to k.hipL.second - 3f, k.hipR.first + 2.3f to k.hipR.second - 3f,
            k.hipR.first + 2.3f to k.hipR.second - 0.5f, k.hipL.first - 2.3f to k.hipL.second - 0.5f), SASH)
        val sway = if (tick % 4 < 2) 0f else 0.8f
        b.capsule(k.hipL.first + 1f, k.hipL.second - 1f, k.hipL.first - 1f + sway, k.hipL.second + 5f, 1.1f, SASH)
        b.capsule(k.hipL.first + 2.5f, k.hipL.second - 1f, k.hipL.first + 1.5f + sway, k.hipL.second + 4f, 1.0f, SASH)
        // vrat
        b.capsule(hx, hy + 5f, hx, sy - 1f, 2.3f, SKIN)
        // ruke: rukav, nadlaktica, zavoji, pesnica
        for ((sh, el, fi) in listOf(Triple(k.shL, k.elL, k.fiL), Triple(k.shR, k.elR, k.fiR))) {
            val mx = (sh.first + el.first) / 2f; val my = (sh.second + el.second) / 2f
            b.capsule(sh.first, sh.second, el.first, el.second, 2.1f, SKIN)
            b.capsule(sh.first, sh.second, mx, my, 2.9f, GI)
            b.capsule(el.first, el.second, fi.first, fi.second, 2.0f, WRAP)
            b.ellipse(fi.first, fi.second, 2.6f, 2.4f, SKIN)
        }
        // glava, uši
        b.ellipse(hx, hy, 5.6f, 6.3f, SKIN)
        b.ellipse(hx - 5.6f, hy + 0.5f, 1.2f, 1.8f, SKIN)
        b.ellipse(hx + 5.6f, hy + 0.5f, 1.2f, 1.8f, SKIN)
        // lice
        val ex = hx.roundToInt(); val ey = hy.roundToInt()
        if (k.face == 2) {
            b.line(ex - 4, ey, ex - 2, ey, LINE); b.line(ex + 2, ey, ex + 4, ey, LINE)
        } else {
            b.set(ex - 4, ey, EYE); b.set(ex - 3, ey, PUPIL); b.set(ex + 2, ey, PUPIL); b.set(ex + 3, ey, EYE)
            b.set(ex - 4, ey + 1, EYE); b.set(ex - 3, ey + 1, PUPIL); b.set(ex + 2, ey + 1, PUPIL); b.set(ex + 3, ey + 1, EYE)
            b.line(ex - 5, ey - 3, ex - 2, ey - 2, LINE); b.line(ex + 1, ey - 2, ex + 4, ey - 3, LINE)
        }
        when (k.face) {
            1 -> { for (x in ex - 1..ex) for (y in ey + 3..ey + 4) b.set(x, y, MOUTH) }
            else -> b.line(ex - 1, ey + 4, ex, ey + 4, LINE)
        }
        drawHair(b, hx, hy, form.hair, tick)
    }

    private fun drawHair(b: Buf, hx: Float, hy: Float, style: Hair, tick: Int) {
        // kapa kose preko temena
        b.poly(listOf(hx - 6.3f to hy - 0.5f, hx - 5.8f to hy - 5f, hx - 3f to hy - 7.4f, hx + 3f to hy - 7.4f,
            hx + 5.8f to hy - 5f, hx + 6.3f to hy - 0.5f, hx + 4f to hy - 4f, hx - 4f to hy - 4f), HAIR)
        fun spike(bx0: Float, by0: Float, bx1: Float, by1: Float, ax: Float, ay: Float) =
            b.poly(listOf(hx + bx0 to hy + by0, hx + ax to hy + ay, hx + bx1 to hy + by1), HAIR)
        val r = Random(tick / 2L * 31 + 7)
        fun j() = if (style == Hair.FLAME) r.nextInt(3) - 1f else 0f
        when (style) {
            Hair.SWEPT -> {  // začešljana unazad i nagore, kraći šiljci
                spike(-6f, -3f, -3f, -6f, -10f, -9f)
                spike(-4f, -6f, 0f, -7f, -5f, -13f)
                spike(-1f, -7f, 3f, -7f, 1f, -14f)
                spike(2f, -7f, 5f, -5f, 7f, -12f)
                spike(4f, -5f, 6f, -2f, 10f, -7f)
            }
            Hair.SPIKED, Hair.FLAME -> {  // uspravljena, viša
                val t = if (style == Hair.FLAME) 1.35f else 1f
                spike(-6f, -2f, -4f, -6f, -12f + j(), -11f * t + j())
                spike(-5f, -6f, -1f, -7f, -7f + j(), -16f * t + j())
                spike(-2f, -7f, 2f, -7f, 0f + j(), -18f * t + j())
                spike(1f, -7f, 5f, -6f, 7f + j(), -16f * t + j())
                spike(4f, -6f, 6f, -2f, 12f + j(), -11f * t + j())
                if (style == Hair.FLAME) {
                    spike(-6f, -1f, -5f, -4f, -14f + j(), -6f + j())
                    spike(5f, -4f, 6f, -1f, 14f + j(), -6f + j())
                }
            }
        }
        // jedan pramen preko čela (asimetričan, prepoznatljiv detalj)
        b.poly(listOf(hx + 0.5f to hy - 5f, hx + 3.5f to hy - 5f, hx + 2.6f to hy - 0.8f), HAIR)
        // zulufi
        b.poly(listOf(hx - 6.2f to hy - 2f, hx - 4.6f to hy - 2f, hx - 5.6f to hy + 2f), HAIR)
        b.poly(listOf(hx + 6.2f to hy - 2f, hx + 4.6f to hy - 2f, hx + 5.6f to hy + 2f), HAIR)
    }

    // ---------- glavni render ----------

    fun render(s: Spec): IntArray {
        val out = IntArray(W * H)
        val shake = if (s.pose == Pose.CHARGE) (if (s.tick % 2 == 0) 0 else 1) else 0
        val k = skel(s.pose, shake, s.bob)
        val b = Buf()
        if (!s.hidden) drawBody(b, k, s.form, s.tick)

        // obris
        val sil = BooleanArray(W * H) { b.m[it] != E }
        for (y in 0 until H) for (x in 0 until W) if (b.get(x, y) == E) {
            if (b.get(x - 1, y).let { it != E && it != OUTLINE } || b.get(x + 1, y).let { it != E && it != OUTLINE } ||
                b.get(x, y - 1).let { it != E && it != OUTLINE } || b.get(x, y + 1).let { it != E && it != OUTLINE }) b.set(x, y, OUTLINE)
        }

        // aura iza lika
        when (s.aura) {
            Aura.FLAME -> drawFlameAura(out, s, k)
            Aura.CALM -> drawCalmAura(out, s, sil)
            Aura.NONE -> {}
        }

        // senka za teleport
        if (s.afterimage != 0 && !s.hidden) {
            for (y in 0 until H) for (x in 0 until W) {
                val v = b.get(x - s.afterimage, y)
                if (v != E && (y % 2 == 0)) out[y * W + x] = 0xFF3A4F8F.toInt()
            }
        }

        // boje lika sa senčenjem (svetlo sleva)
        for (y in 0 until H) for (x in 0 until W) {
            val v = b.get(x, y)
            if (v == E) continue
            if (s.scan && y % 2 == 1) continue
            val c = if (s.white) (if (v == OUTLINE) 0xFFBFD4FF.toInt() else 0xFFFFFFFF.toInt()) else when (v) {
                OUTLINE, LINE -> C_OUT
                EYE -> 0xFFFFFFFF.toInt()
                PUPIL -> s.form.pupil
                MOUTH -> 0xFF6E1A26.toInt()
                HAIR -> when {
                    b.get(x + 1, y) != HAIR || b.get(x, y + 1) != HAIR -> s.form.hairShadow
                    b.get(x - 1, y) != HAIR -> s.form.hairLight
                    else -> s.form.hairBase
                }
                else -> {
                    val (cb, cs) = base.getValue(v)
                    val shade = b.get(x + 1, y) != v || (v == GI && b.get(x + 2, y) != v)
                    if (shade) cs else cb
                }
            }
            out[y * W + x] = c
        }

        // varnice
        val sp = s.form.sparks
        if (s.aura == Aura.FLAME && sp != null && !s.hidden) {
            val r = Random(s.tick * 977L + 3)
            repeat(2) {
                var x = (k.head.first + r.nextInt(30) - 15).roundToInt()
                var y = (k.head.second + r.nextInt(40) - 6).roundToInt()
                repeat(5) {
                    val nx = x + r.nextInt(5) - 2; val ny = y + r.nextInt(3) + 1
                    lineOver(out, x, y, nx, ny, sp)
                    x = nx; y = ny
                }
            }
        }

        // udarni talas / zrak
        s.ring?.let { t ->
            val cx = 32f; val cy = 40f + OY / 2
            val rr = 6f + t * 40f
            for (y in 0 until H) for (x in 0 until W) {
                val d = hypot(x + 0.5f - cx, (y + 0.5f - cy) * 0.8f)
                if (abs(d - rr) < 1.2f) out[y * W + x] = 0xFFFFFFFF.toInt()
                else if (abs(d - rr + 2.5f) < 1f) out[y * W + x] = s.form.auraCore
            }
        }
        s.streak?.let { t ->
            val top = 0; val bottom = (H * t).roundToInt()
            for (y in top until bottom) {
                out[y * W + 31] = 0xFFFFFFFF.toInt(); out[y * W + 32] = 0xFFFFFFFF.toInt()
                out[y * W + 30] = 0xFF9FC6FF.toInt(); out[y * W + 33] = 0xFF9FC6FF.toInt()
            }
        }
        return out
    }

    private fun lineOver(out: IntArray, x0: Int, y0: Int, x1: Int, y1: Int, c: Int) {
        val tmp = Buf(); tmp.line(x0, y0, x1, y1, 1)
        for (i in tmp.m.indices) if (tmp.m[i] != 0) out[i] = c
    }

    /** Plamena aura: spoljni i unutrašnji sloj sa šiljcima koji trepere, plus čestice koje se dižu. */
    private fun drawFlameAura(out: IntArray, s: Spec, k: Skel) {
        val r = Random(s.tick * 131L + 17)
        val cx = k.head.first; val cy = 36f + OY
        val big = if (s.form == Form.GOLD3) 1.15f else if (s.form == Form.GOLD2 || s.form == Form.BLUE) 1.07f else 1f
        fun layer(rx: Float, ry: Float, spike: Float, color: Int) {
            val pts = ArrayList<Pair<Float, Float>>()
            val n = 22
            for (i in 0 until n) {
                val a = PI * 2 * i / n - PI / 2
                val up = -sin(a).toFloat()   // 1 = gore
                var rad = 1f
                if (up > 0.1f && i % 2 == 0) rad += spike * up * (0.6f + r.nextFloat() * 0.6f)
                val x = cx + cos(a).toFloat() * rx * rad * (if (up > 0) 0.85f else 1f)
                val y = cy - sin(a).toFloat() * ry * rad * (if (up < 0) 0.82f else 1f)
                pts += x to y
            }
            val b = Buf(); b.poly(pts, 1)
            for (i in b.m.indices) if (b.m[i] != 0) out[i] = color
        }
        layer(23f * big, 34f * big, 0.42f, s.form.auraOuter)
        layer(19f * big, 30f * big, 0.32f, blend(s.form.auraOuter, s.form.auraCore, 0.45f))
        layer(15f * big, 26f * big, 0.22f, blend(s.form.auraOuter, s.form.auraCore, 0.8f))
        // čestice
        repeat(10) {
            val px = (cx + r.nextInt(44) - 22).roundToInt()
            val py = ((s.tick * 3 + r.nextInt(H)) % H)
            val yy = H - 1 - py
            if (px in 0 until W && yy in 1 until H) {
                out[yy * W + px] = s.form.auraCore; out[(yy - 1) * W + px] = s.form.auraCore
            }
        }
    }

    /** Mirna aura: tanki srebrni sjaj koji treperi oko siluete i spore čestice. */
    private fun drawCalmAura(out: IntArray, s: Spec, sil: BooleanArray) {
        val r = Random(s.tick * 53L + 5)
        val dist = IntArray(W * H) { if (sil[it]) 0 else 99 }
        repeat(4) { pass ->
            for (y in 0 until H) for (x in 0 until W) {
                val i = y * W + x
                if (dist[i] != 99) continue
                val n = listOf(x - 1 to y, x + 1 to y, x to y - 1, x to y + 1)
                if (n.any { (nx, ny) -> nx in 0 until W && ny in 0 until H && dist[ny * W + nx] == pass }) dist[i] = pass + 1
            }
        }
        for (i in dist.indices) {
            val d = dist[i]
            if (d == 3 && r.nextInt(10) < 7) out[i] = 0xFF7C8699.toInt()
            if (d == 2 && r.nextInt(10) < 4) out[i] = 0xFFE6ECF6.toInt()
        }
        repeat(5) {
            val x = r.nextInt(W); val y = ((s.tick + r.nextInt(H * 2)) / 2) % H
            out[(H - 1 - y) * W + x] = 0xFFCFD8E6.toInt()
        }
    }

    private fun blend(a: Int, b: Int, t: Float): Int {
        fun ch(c: Int, sh: Int) = (c shr sh) and 0xFF
        fun mix(sh: Int) = (ch(a, sh) * (1 - t) + ch(b, sh) * t).roundToInt()
        return (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }

}
