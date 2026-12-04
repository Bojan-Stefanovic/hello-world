package com.aodvreme

import com.aodvreme.Fighter.Aura
import com.aodvreme.Fighter.Form
import com.aodvreme.Fighter.Pose
import com.aodvreme.Fighter.Spec
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Tok animacije punjenja:
 *  punjač priključen → ulazak (zrak + pojavljivanje) → borbeni stav (2 s, meri se baterija) →
 *  punjenje u fazi prema procentu → transformacija pri prelasku praga → na 100% mirna levitacija.
 *  Punjač otkačen → teleport (~2 s) i nestaje.
 */
class ChargeDirector {
    enum class Phase { HIDDEN, ENTER, STANCE, CHARGE, TRANSFORM, FULL, EXIT }

    var phase = Phase.HIDDEN; private set
    private var phaseStart = 0L
    private var form = Form.BASE
    private var nextForm = Form.BASE
    private var exitFromFull = false

    val active get() = phase != Phase.HIDDEN

    private fun go(p: Phase, now: Long) { phase = p; phaseStart = now }

    fun update(now: Long, plugged: Boolean, level: Int) {
        val t = now - phaseStart
        val target = Form.forLevel(level)
        if (!plugged) {
            if (phase != Phase.HIDDEN && phase != Phase.EXIT) { exitFromFull = phase == Phase.FULL; go(Phase.EXIT, now) }
        } else if (phase == Phase.HIDDEN || phase == Phase.EXIT) {
            form = Form.BASE; go(Phase.ENTER, now); return
        }
        when (phase) {
            Phase.ENTER -> if (t >= ENTER_MS) go(Phase.STANCE, now)
            Phase.STANCE -> if (t >= STANCE_MS) {
                if (target == Form.BASE) go(Phase.CHARGE, now) else { nextForm = target; go(Phase.TRANSFORM, now) }
            }
            Phase.CHARGE, Phase.FULL -> if (target != form) { nextForm = target; go(Phase.TRANSFORM, now) }
            Phase.TRANSFORM -> if (t >= TRANSFORM_MS) {
                form = nextForm
                go(if (form == Form.SILVER) Phase.FULL else Phase.CHARGE, now)
            }
            Phase.EXIT -> if (t >= EXIT_MS) go(Phase.HIDDEN, now)
            Phase.HIDDEN -> {}
        }
    }

    /** Sličica za trenutno stanje; null = ništa se ne crta. */
    fun spec(now: Long): Spec? {
        val t = now - phaseStart
        val tick = (now / FRAME_MS).toInt()
        val bobStance = if ((tick / 5) % 2 == 0) 0 else 1
        return when (phase) {
            Phase.HIDDEN -> null
            Phase.ENTER -> when {
                t < 450 -> Spec(Pose.STANCE, Form.BASE, tick, streak = t / 450f, hidden = true)
                t < 1100 -> Spec(Pose.STANCE, Form.BASE, tick, scan = tick % 2 == 0, hidden = tick % 3 == 0,
                    streak = if (t < 650) 1f - (t - 450) / 200f else null)
                else -> Spec(Pose.STANCE, Form.BASE, tick)
            }
            Phase.STANCE -> Spec(Pose.STANCE, Form.BASE, tick, bob = bobStance)
            Phase.CHARGE -> Spec(Pose.CHARGE, form, tick, Aura.FLAME)
            Phase.TRANSFORM -> {
                val p = t / TRANSFORM_MS.toFloat()
                val silverEnd = nextForm == Form.SILVER && p > 0.7f
                when {
                    p < 0.35f -> Spec(Pose.CHARGE, form, tick, Aura.FLAME, white = true, ring = p / 0.35f * 0.35f)
                    p < 0.7f -> Spec(Pose.CHARGE, nextForm, tick, Aura.FLAME, white = tick % 2 == 0, ring = 0.35f + (p - 0.35f) / 0.35f * 0.4f)
                    silverEnd -> Spec(Pose.LEVITATE, Form.SILVER, tick, Aura.CALM, ring = if (p < 0.9f) 0.75f + (p - 0.7f) else null)
                    else -> Spec(Pose.CHARGE, nextForm, tick, Aura.FLAME, ring = if (p < 0.9f) 0.75f + (p - 0.7f) else null)
                }
            }
            Phase.FULL -> Spec(Pose.LEVITATE, Form.SILVER, tick, Aura.CALM, bob = (sin(now / 650.0) * 1.4).roundToInt())
            Phase.EXIT -> {
                val pose = if (exitFromFull) Pose.LEVITATE else Pose.STANCE
                val aura = if (exitFromFull) Aura.CALM else Aura.NONE
                when {
                    t < 500 -> Spec(pose, form, tick, aura)
                    t < 1500 -> Spec(pose, form, tick, scan = true, hidden = tick % 3 == 2,
                        afterimage = if (tick % 2 == 0) 3 + (t / 250).toInt() else -(3 + (t / 250).toInt()))
                    else -> Spec(pose, form, tick, streak = 1f - (t - 1500) / 500f, hidden = true)
                }
            }
        }
    }

    companion object {
        const val FRAME_MS = 90L
        private const val ENTER_MS = 1300L
        private const val STANCE_MS = 2000L
        private const val TRANSFORM_MS = 1200L
        private const val EXIT_MS = 2000L
    }
}
