package ir.irandrive

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class CarTest {
    private fun drive(p: Preset): Car { val c = Car(); c.preset = p; val i = Input(); i.gas = true
        repeat(300) { c.step(i, 1f / 60) }; return c }
    @Test fun presetsDiffer() = assertTrue(drive(Preset.ARCADE).speed > drive(Preset.SIMULATION).speed)
    @Test fun brakeStopsThenReverses() { val c = drive(Preset.ARCADE); val i = Input(); i.brake = true
        repeat(600) { c.step(i, 1f / 60) }; assertTrue(c.speed < 0f) }
    @Test fun leftTurnsLeft() { val c = drive(Preset.ARCADE); val i = Input(); i.left = true
        repeat(30) { c.step(i, 1f / 60) }; assertTrue(c.heading > 0f && abs(c.heading) < 3f) }
}
