package com.aodvreme

/**
 * Tok animacije punjenja:
 *  punjač priključen → dolazak (teleport) → mirovanje (2 s, meri se baterija) →
 *  forma prema procentu; pri prelasku praga prelaz (bljesak), forma po forma →
 *  na 100% srebrna forma.
 *  Punjač otkačen → smiri se (bljesak, nazad u osnovnu formu) → teleport i nestaje.
 */
class ChargeDirector {
    enum class Phase { HIDDEN, ENTER, STANCE, CHARGE, TRANSFORM, FULL, EXIT }

    /** Forma: sekvenca petlje, sekvenca prelaza u nju i trajanje jedne sličice petlje. */
    enum class Form(val loop: String, val into: String?, val frameMs: Long) {
        BASE("base", null, 90), GOLD("gold", "t_gold", 90), GOLD2("gold2", "t_gold2", 90),
        GOLD3("gold3", "t_gold3", 90), BLUE("blue", "t_blue", 90), SILVER("silver", "t_silver", 180);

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

    /** Jedna sličica: sekvenca i redni broj u njoj. */
    data class Shot(val seq: String, val index: Int)

    var phase = Phase.HIDDEN; private set
    var form = Form.BASE; private set
    private var phaseStart = 0L
    private var nextForm = Form.BASE
    private var exitFrom = Form.BASE

    val active get() = phase != Phase.HIDDEN

    private fun go(p: Phase, now: Long) { phase = p; phaseStart = now }

    /** Ka cilju se ide forma po forma (svaki prelaz se vidi); naniže bez prelaza. */
    private fun step(target: Form, now: Long) {
        when {
            target.ordinal > form.ordinal -> { nextForm = Form.entries[form.ordinal + 1]; go(Phase.TRANSFORM, now) }
            target.ordinal < form.ordinal -> { form = target; go(if (form == Form.SILVER) Phase.FULL else Phase.CHARGE, now) }
        }
    }

    fun update(now: Long, plugged: Boolean, level: Int) {
        val t = now - phaseStart
        val target = Form.forLevel(level)
        if (!plugged) {
            if (phase != Phase.HIDDEN && phase != Phase.EXIT) {
                exitFrom = if (phase == Phase.TRANSFORM) nextForm else form
                go(Phase.EXIT, now)
            }
        } else if (phase == Phase.HIDDEN || phase == Phase.EXIT) {
            form = Form.BASE; go(Phase.ENTER, now); return
        }
        when (phase) {
            Phase.ENTER -> if (t >= ENTER_MS) go(Phase.STANCE, now)
            Phase.STANCE -> if (t >= STANCE_MS) { go(Phase.CHARGE, now); step(target, now) }
            Phase.CHARGE, Phase.FULL -> if (target != form) step(target, now)
            Phase.TRANSFORM -> if (t >= TRANSFORM_MS) {
                form = nextForm
                go(if (form == Form.SILVER) Phase.FULL else Phase.CHARGE, now)
                if (target != form) step(target, now)
            }
            Phase.EXIT -> if (t >= exitMs()) go(Phase.HIDDEN, now)
            Phase.HIDDEN -> {}
        }
    }

    private fun powerDownMs() = if (exitFrom == Form.BASE) 0L else POWER_DOWN_MS
    private fun exitMs() = powerDownMs() + DEPART_MS

    private fun loopFrame(seq: String, now: Long, ms: Long) = Shot(seq, ((now / ms) % Sprites.COUNT.getValue(seq)).toInt())

    /** Sličica za trenutno stanje; null = ništa se ne crta. */
    fun shot(now: Long): Shot? {
        val t = now - phaseStart
        return when (phase) {
            Phase.HIDDEN -> null
            Phase.ENTER -> Shot("arrive", (t / SLOW_MS).toInt().coerceAtMost(4))
            Phase.STANCE -> loopFrame("idle", now, SLOW_MS)
            Phase.CHARGE -> loopFrame(form.loop, now, form.frameMs)
            Phase.FULL -> loopFrame(Form.SILVER.loop, now, Form.SILVER.frameMs)
            Phase.TRANSFORM -> {
                // nabijanje → bljesak → silueta → nova forma
                var acc = 0L; var idx = 3
                for (i in TRANSFORM_STEPS.indices) { acc += TRANSFORM_STEPS[i]; if (t < acc) { idx = i; break } }
                Shot(nextForm.into!!, idx)
            }
            Phase.EXIT -> {
                val pd = powerDownMs()
                when {
                    t < pd && t < 150 -> loopFrame(exitFrom.loop, now, exitFrom.frameMs)
                    t < pd && t < 400 -> Shot(exitFrom.into!!, 1)          // bljesak
                    t < pd -> Shot("t_gold", 0)                             // osnovna forma, bez aure
                    else -> Shot("depart", ((t - pd) / SLOW_MS).toInt().coerceAtMost(4))
                }
            }
        }
    }

    companion object {
        const val FRAME_MS = 90L
        private const val SLOW_MS = 180L                     // dolazak, mirovanje, odlazak
        private val TRANSFORM_STEPS = longArrayOf(300, 200, 250, 450)
        private val TRANSFORM_MS = TRANSFORM_STEPS.sum()
        private const val ENTER_MS = 5 * SLOW_MS + 200
        private const val STANCE_MS = 2000L
        private const val POWER_DOWN_MS = 600L
        private const val DEPART_MS = 5 * SLOW_MS + 100
    }
}
