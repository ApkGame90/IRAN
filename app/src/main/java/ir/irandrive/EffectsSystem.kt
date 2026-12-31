package ir.irandrive

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.*
import kotlin.random.Random

/**
 * Pooled, zero-allocation particle system for rain streaks, desert/off-road dust,
 * drift tire smoke, and exhaust puffs.
 */
class ParticleSystem(private val maxCap: Int = 640) {
    private val px = FloatArray(maxCap)
    private val py = FloatArray(maxCap)
    private val pz = FloatArray(maxCap)
    private val vx = FloatArray(maxCap)
    private val vy = FloatArray(maxCap)
    private val vz = FloatArray(maxCap)
    private val cr = FloatArray(maxCap)
    private val cg = FloatArray(maxCap)
    private val cb = FloatArray(maxCap)
    private val ca = FloatArray(maxCap)
    private val sz = FloatArray(maxCap)
    private val life = FloatArray(maxCap)
    private val maxLife = FloatArray(maxCap)

    private var activeCount = 0
    private var cursor = 0
    private val packed = FloatArray(maxCap * 8) // x,y,z, r,g,b,a, size
    private val buf: FloatBuffer = ByteBuffer.allocateDirect(packed.size * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer()
    private var vbo = 0
    private val rng = Random(42)

    private fun spawn(
        x: Float, y: Float, z: Float,
        vx_: Float, vy_: Float, vz_: Float,
        r: Float, g: Float, b: Float, a: Float,
        size: Float, ttl: Float, limit: Int
    ) {
        val cap = min(limit, maxCap)
        if (cap <= 0) return
        val i = cursor % cap
        cursor = (cursor + 1) % cap
        px[i] = x; py[i] = y; pz[i] = z
        vx[i] = vx_; vy[i] = vy_; vz[i] = vz_
        cr[i] = r; cg[i] = g; cb[i] = b; ca[i] = a
        sz[i] = size; life[i] = ttl; maxLife[i] = ttl
    }

    fun update(car: Car, atmo: AtmosphereState, quality: GraphicsQuality, dt: Float) {
        if (!quality.enableParticles || quality.maxParticles <= 0) {
            activeCount = 0
            return
        }
        val limit = min(quality.maxParticles, maxCap)
        val fx = sin(car.heading)
        val fz = cos(car.heading)
        val rx = cos(car.heading)
        val rz = -sin(car.heading)

        // Rain drops around car
        if (atmo.rainIntensity > 0.1f) {
            val drops = (atmo.rainIntensity * (limit * 0.08f)).toInt().coerceIn(2, 22)
            for (k in 0 until drops) {
                val dx = (rng.nextFloat() - 0.5f) * 34f
                val dz = rng.nextFloat() * 44f - 8f
                spawn(
                    car.x + dx, 14f + rng.nextFloat() * 6f, car.z + dz,
                    -0.4f, -24f, -1f,
                    0.78f, 0.85f, 0.96f, 0.55f,
                    16f, 0.72f, limit
                )
            }
        }

        // Tire smoke on drift / handbrake
        if (car.driftFactor > 0.25f) {
            for (side in floatArrayOf(-0.85f, 0.85f)) {
                val wx = car.x - fx * 1.35f + rx * side
                val wz = car.z - fz * 1.35f + rz * side
                spawn(
                    wx, 0.25f, wz,
                    (rng.nextFloat() - 0.5f) * 1.4f, 0.9f + rng.nextFloat() * 0.7f, (rng.nextFloat() - 0.5f) * 1.4f,
                    0.85f, 0.85f, 0.86f, 0.45f * car.driftFactor,
                    220f, 1.15f, limit
                )
            }
        }

        // Off-road dust trails
        if (car.offRoad && car.surface.dustEnabled && abs(car.speed) > 3f) {
            val isSand = car.surface == SurfaceType.SAND
            val rCol = if (isSand) 0.82f else 0.48f
            val gCol = if (isSand) 0.69f else 0.42f
            val bCol = if (isSand) 0.48f else 0.30f
            for (side in floatArrayOf(-0.9f, 0.9f)) {
                val wx = car.x - fx * 1.5f + rx * side
                val wz = car.z - fz * 1.5f + rz * side
                spawn(
                    wx, 0.28f, wz,
                    (rng.nextFloat() - 0.5f) * 1.8f, 1.2f + rng.nextFloat() * 0.9f, (rng.nextFloat() - 0.5f) * 1.8f,
                    rCol, gCol, bCol, 0.42f,
                    260f, 0.95f, limit
                )
            }
        }

        // Emissive exhaust flames / backfire bursts + subtle smoke puff under throttle
        if (car.throttleAmount > 0.5f && rng.nextFloat() < 0.42f) {
            for (side in floatArrayOf(-0.42f, 0.42f)) {
                val ex = car.x - fx * 2.25f + rx * side
                val ez = car.z - fz * 2.25f + rz * side
                if (abs(car.speed) > 10f || car.driftFactor > 0.25f) {
                    // Hot blue-white inner core + bright amber-orange flame tongue
                    spawn(ex, 0.33f, ez, -fx * (2.6f + rng.nextFloat() * 1.8f), 0.12f, -fz * (2.6f + rng.nextFloat() * 1.8f),
                        1.0f, 0.62f + rng.nextFloat() * 0.28f, 0.14f, 0.96f, 118f + rng.nextFloat() * 48f, 0.14f, limit)
                    if (rng.nextFloat() < 0.45f) {
                        spawn(ex, 0.33f, ez, -fx * 3.2f, 0.08f, -fz * 3.2f,
                            1.0f, 0.92f, 0.62f, 1.0f, 68f, 0.09f, limit)
                    }
                } else {
                    spawn(ex, 0.32f, ez, -fx * 1.2f, 0.45f, -fz * 1.2f, 0.72f, 0.72f, 0.76f, 0.26f, 95f, 0.55f, limit)
                }
            }
        }

        activeCount = 0
        for (i in 0 until limit) {
            if (life[i] <= 0f) continue
            life[i] -= dt
            if (life[i] <= 0f) continue
            px[i] += vx[i] * dt
            py[i] += vy[i] * dt
            pz[i] += vz[i] * dt
            val fade = (life[i] / max(maxLife[i], 0.01f)).coerceIn(0f, 1f)
            val o = activeCount * 8
            packed[o] = px[i]
            packed[o + 1] = py[i]
            packed[o + 2] = pz[i]
            packed[o + 3] = cr[i]
            packed[o + 4] = cg[i]
            packed[o + 5] = cb[i]
            packed[o + 6] = ca[i] * fade
            packed[o + 7] = sz[i]
            activeCount++
        }
    }

    fun draw(program: Int, mvp: FloatArray) {
        if (activeCount == 0) return
        if (vbo == 0) {
            val ids = IntArray(1)
            GLES30.glGenBuffers(1, ids, 0)
            vbo = ids[0]
        }
        buf.position(0)
        buf.put(packed, 0, activeCount * 8).position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, activeCount * 8 * 4, buf, GLES30.GL_DYNAMIC_DRAW)

        GLES30.glUseProgram(program)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(program, "uMVP"), 1, false, mvp, 0)
        val stride = 8 * 4
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 4, GLES30.GL_FLOAT, false, stride, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 1, GLES30.GL_FLOAT, false, stride, 7 * 4)
        GLES30.glDrawArrays(GLES30.GL_POINTS, 0, activeCount)
    }

    fun release() {
        if (vbo != 0) {
            GLES30.glDeleteBuffers(1, intArrayOf(vbo), 0)
            vbo = 0
        }
    }
}

/**
 * Ring-buffered tire mark / skid decal strip left on asphalt during drift or hard braking.
 */
class TireMarksSystem(private val maxMarks: Int = 400) {
    private val data = FloatArray(maxMarks * 6 * 4) // 6 verts/quad, (x,y,z,alpha)
    private val buf: FloatBuffer = ByteBuffer.allocateDirect(data.size * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer()
    private var cursor = 0
    private var count = 0
    private var vbo = 0
    private var prevValid = false
    private var prevLX = 0f; private var prevLZ = 0f
    private var prevRX = 0f; private var prevRZ = 0f

    fun clear() {
        cursor = 0
        count = 0
        prevValid = false
    }

    fun update(car: Car, quality: GraphicsQuality) {
        if (!quality.enableTireMarks || quality.maxTireMarks <= 0) {
            prevValid = false
            return
        }
        val active = (car.driftFactor > 0.30f || (car.brakeLightActive && abs(car.speed) > 8f)) && !car.offRoad
        val fx = sin(car.heading)
        val fz = cos(car.heading)
        val rx = cos(car.heading)
        val rz = -sin(car.heading)
        val lx = car.x - fx * 1.32f - rx * 0.82f
        val lz = car.z - fz * 1.32f - rz * 0.82f
        val rtx = car.x - fx * 1.32f + rx * 0.82f
        val rtz = car.z - fz * 1.32f + rz * 0.82f

        if (!active) {
            prevValid = false
            return
        }
        if (prevValid) {
            val dx = lx - prevLX; val dz = lz - prevLZ
            if (dx * dx + dz * dz > 0.16f) {
                val cap = min(quality.maxTireMarks, maxMarks)
                val alpha = (0.4f + car.driftFactor * 0.6f).coerceIn(0.2f, 1f)
                addQuad(prevLX, prevLZ, lx, lz, rx, rz, alpha, cap)
                addQuad(prevRX, prevRZ, rtx, rtz, rx, rz, alpha, cap)
                prevLX = lx; prevLZ = lz
                prevRX = rtx; prevRZ = rtz
            }
        } else {
            prevLX = lx; prevLZ = lz
            prevRX = rtx; prevRZ = rtz
            prevValid = true
        }
    }

    private fun addQuad(x0: Float, z0: Float, x1: Float, z1: Float, rx: Float, rz: Float, alpha: Float, cap: Int) {
        val hw = 0.12f
        val y = 0.018f
        val base = (cursor % cap) * 24
        cursor = (cursor + 1) % cap
        if (count < cap) count++

        fun setV(k: Int, px: Float, pz: Float, a: Float) {
            val o = base + k * 4
            data[o] = px; data[o + 1] = y; data[o + 2] = pz; data[o + 3] = a
        }
        setV(0, x0 - rx * hw, z0 - rz * hw, alpha * 0.85f)
        setV(1, x0 + rx * hw, z0 + rz * hw, alpha * 0.85f)
        setV(2, x1 + rx * hw, z1 + rz * hw, alpha)
        setV(3, x0 - rx * hw, z0 - rz * hw, alpha * 0.85f)
        setV(4, x1 + rx * hw, z1 + rz * hw, alpha)
        setV(5, x1 - rx * hw, z1 - rz * hw, alpha)
    }

    fun draw(program: Int, mvp: FloatArray) {
        if (count == 0) return
        if (vbo == 0) {
            val ids = IntArray(1)
            GLES30.glGenBuffers(1, ids, 0)
            vbo = ids[0]
        }
        val verts = count * 6
        buf.position(0)
        buf.put(data, 0, verts * 4).position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verts * 4 * 4, buf, GLES30.GL_DYNAMIC_DRAW)

        GLES30.glUseProgram(program)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(program, "uMVP"), 1, false, mvp, 0)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 16, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 1, GLES30.GL_FLOAT, false, 16, 12)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, verts)
    }

    fun release() {
        if (vbo != 0) {
            GLES30.glDeleteBuffers(1, intArrayOf(vbo), 0)
            vbo = 0
        }
    }
}
