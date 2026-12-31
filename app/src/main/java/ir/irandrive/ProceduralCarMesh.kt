package ir.irandrive

import android.opengl.GLES30
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

enum class CarBodyStyle {
    SEDAN,
    HATCHBACK,
    SUV,
    PICKUP,
    COUPE,
    SUPERCAR
}

/**
 * Multi-part smooth-normal procedural 3D car mesh builder for all 51 catalog vehicles.
 * Used whenever an external licensed .glb file is not yet bundled in assets/models/vehicles/.
 * Every vehicle is lofted along longitudinal stations using its real-world length, width,
 * height, wheelbase, wheel radius, and body style (sedan, hatchback, SUV, pickup, coupe, supercar).
 */
class CarPartMesh(private val data: FloatArray, val vertexCount: Int) {
    private var vbo = 0

    fun upload() {
        if (vertexCount == 0) return
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        vbo = ids[0]
        val fb = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        fb.put(data).position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, fb, GLES30.GL_STATIC_DRAW)
    }

    fun draw() {
        if (vertexCount == 0 || vbo == 0) return
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        val stride = 11 * 4
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, stride, 6 * 4)
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 3, GLES30.GL_FLOAT, false, stride, 8 * 4)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, vertexCount)
    }

    fun release() {
        if (vbo != 0) {
            GLES30.glDeleteBuffers(1, intArrayOf(vbo), 0)
            vbo = 0
        }
    }
}

class ProceduralCarMesh(val vehicleId: String, val spec: VehicleSpec) {
    val body: CarPartMesh
    val glass: CarPartMesh
    val trim: CarPartMesh
    val headlights: CarPartMesh
    val taillights: CarPartMesh
    val spoiler: CarPartMesh
    val bodyKit: CarPartMesh
    val tire: CarPartMesh
    val rim: CarPartMesh
    val wheelPositions: Array<FloatArray> // [x, y, z, isFront]

    val totalTriangles: Int

    init {
        val style = detectStyle(spec)
        val L = spec.lengthM
        val W = spec.widthM
        val H = spec.heightM
        val wr = spec.wheelRadiusM
        val wb = spec.wheelbaseM
        val zFront = wb * 0.5f
        val zRear = -wb * 0.5f
        val trackHalf = W * 0.455f

        val bodyB = Builder()
        val glassB = Builder()
        val trimB = Builder()
        val headB = Builder()
        val tailB = Builder()
        val spoilerB = Builder()
        val kitB = Builder()
        val tireB = Builder()
        val rimB = Builder()

        // 1) Sculpted high-poly lofted chassis + cabin (28 longitudinal stations)
        val stations = 28
        val rings = Array(stations) { FloatArray(10 * 3) } // 10-point cross-section around perimeter
        val clearances = FloatArray(stations)
        val roofHeights = FloatArray(stations)
        val widths = FloatArray(stations)

        val baseClear = (wr * 0.52f).coerceIn(0.14f, 0.38f)
        for (i in 0 until stations) {
            val t = i.toFloat() / (stations - 1) // 0 = rear bumper, 1 = front bumper
            val z = (t - 0.5f) * L
            val noseTaper = smoothstep(0.0f, 0.14f, t) * smoothstep(1.0f, 0.86f, t)
            val widthMul = 0.80f + 0.20f * noseTaper
            // Subtle muscular wheel-arch flare near front and rear axles
            val archF = exp(-((z - zFront) * (z - zFront)) / (wr * wr * 2.2f))
            val archR = exp(-((z - zRear) * (z - zRear)) / (wr * wr * 2.2f))
            val flare = (archF + archR) * 0.055f * W
            val hw = W * 0.5f * widthMul + flare

            val hoodH = when (style) {
                CarBodyStyle.SUPERCAR -> H * 0.58f
                CarBodyStyle.COUPE -> H * 0.60f
                CarBodyStyle.SUV -> H * 0.58f
                CarBodyStyle.PICKUP -> H * 0.58f
                CarBodyStyle.HATCHBACK -> H * 0.57f
                CarBodyStyle.SEDAN -> H * 0.56f
            }
            val beltH = hoodH * (0.94f + 0.08f * (1f - t))
            val topY = profileHeight(t, H, hoodH, baseClear, style)
            val clearY = baseClear + (if (t > 0.90f || t < 0.08f) 0.04f else 0f)
            val tumble = if (topY > beltH + 0.05f) 0.72f else 0.94f
            val rhw = hw * tumble

            clearances[i] = clearY
            roofHeights[i] = topY
            widths[i] = hw

            // 10-point symmetric cross section (counter-clockwise looking toward +Z)
            val midY = clearY + (beltH - clearY) * 0.48f
            val crownY = topY + (if (topY > beltH + 0.05f) 0.03f else 0.015f)
            val pts = arrayOf(
                floatArrayOf(0f, clearY, z),
                floatArrayOf(hw * 0.86f, clearY + 0.02f, z),
                floatArrayOf(hw, midY, z),
                floatArrayOf(hw * 0.96f, beltH, z),
                floatArrayOf(rhw, topY, z),
                floatArrayOf(0f, crownY, z),
                floatArrayOf(-rhw, topY, z),
                floatArrayOf(-hw * 0.96f, beltH, z),
                floatArrayOf(-hw, midY, z),
                floatArrayOf(-hw * 0.86f, clearY + 0.02f, z)
            )
            for (k in 0 until 10) {
                rings[i][k * 3] = pts[k][0]
                rings[i][k * 3 + 1] = pts[k][1]
                rings[i][k * 3 + 2] = pts[k][2]
            }
        }

        // Connect longitudinal rings smoothly
        for (i in 0 until stations - 1) {
            val r0 = rings[i]
            val r1 = rings[i + 1]
            val u0 = i.toFloat() / (stations - 1)
            val u1 = (i + 1).toFloat() / (stations - 1)
            for (k in 0 until 10) {
                val kn = (k + 1) % 10
                val isUpperGreenhouse = (k == 3 || k == 6) && i in 6..19
                val target = if (isUpperGreenhouse && roofHeights[i] > H * 0.72f) glassB else bodyB
                target.quadSmooth(
                    r0[k * 3], r0[k * 3 + 1], r0[k * 3 + 2],
                    r0[kn * 3], r0[kn * 3 + 1], r0[kn * 3 + 2],
                    r1[kn * 3], r1[kn * 3 + 1], r1[kn * 3 + 2],
                    r1[k * 3], r1[k * 3 + 1], r1[k * 3 + 2],
                    u0, k / 10f, u1, (k + 1) / 10f
                )
            }
        }
        // Cap front and rear ends
        capRing(bodyB, rings[0], flip = true)
        capRing(bodyB, rings[stations - 1], flip = false)

        // 2) Windshield & rear glass inset panels
        val wsZ0 = (0.64f - 0.5f) * L
        val wsZ1 = (0.50f - 0.5f) * L
        val wsW = W * 0.38f
        glassB.quad(
            -wsW, H * 0.62f, wsZ0,
            wsW, H * 0.62f, wsZ0,
            wsW * 0.88f, H * 0.94f, wsZ1,
            -wsW * 0.88f, H * 0.94f, wsZ1
        )
        val rwZ0 = (0.20f - 0.5f) * L
        val rwZ1 = (0.31f - 0.5f) * L
        glassB.quad(
            wsW * 0.88f, H * 0.94f, rwZ1,
            wsW, H * 0.66f, rwZ0,
            -wsW, H * 0.66f, rwZ0,
            -wsW * 0.88f, H * 0.94f, rwZ1
        )

        // 3) Side mirrors
        for (side in floatArrayOf(-1f, 1f)) {
            val mx = side * (W * 0.52f)
            val my = H * 0.60f
            val mz = L * 0.14f
            bodyB.box(mx, my, mz, 0.19f, 0.10f, 0.14f)
            trimB.box(mx - side * 0.08f, my - 0.02f, mz, 0.10f, 0.04f, 0.06f)
        }

        // 4) Front grille, intakes & rear diffuser + dual exhaust tips
        val frontZ = L * 0.502f
        val rearZ = -L * 0.502f
        trimB.box(0f, baseClear + 0.10f, frontZ, W * 0.46f, H * 0.18f, 0.06f)
        trimB.box(0f, baseClear + 0.02f, rearZ, W * 0.62f, H * 0.12f, 0.07f)
        for (side in floatArrayOf(-1f, 1f)) {
            trimB.cylinderZ(side * W * 0.25f, baseClear + 0.07f, rearZ - 0.03f, 0.045f, 0.12f, 12)
        }

        // 5) Headlights & Taillights
        val hlY = H * 0.47f
        val tlY = H * 0.50f
        for (side in floatArrayOf(-1f, 1f)) {
            headB.box(side * W * 0.34f, hlY, frontZ, W * 0.17f, H * 0.09f, 0.06f)
            tailB.box(side * W * 0.34f, tlY, rearZ, W * 0.19f, H * 0.085f, 0.06f)
        }

        // 6) Optional sculpted GT rear spoiler (toggled via garage)
        val spZ = -L * 0.42f
        val spY = H * 0.64f
        spoilerB.box(0f, spY + 0.20f, spZ, W * 0.90f, 0.045f, 0.28f)
        for (side in floatArrayOf(-1f, 1f)) {
            spoilerB.box(side * W * 0.32f, spY, spZ, 0.05f, 0.22f, 0.18f)
            spoilerB.box(side * W * 0.45f, spY + 0.18f, spZ, 0.03f, 0.14f, 0.30f) // endplate
        }

        // 7) Optional aero body kit (front splitter + side skirts)
        kitB.box(0f, baseClear - 0.04f, L * 0.47f, W * 0.96f, 0.04f, 0.24f)
        for (side in floatArrayOf(-1f, 1f)) {
            kitB.box(side * (W * 0.485f), baseClear - 0.02f, 0f, 0.09f, 0.08f, wb * 0.92f)
        }

        // 8) High-segment detailed wheels: rubber tire torus/cylinder + 5-spoke alloy rim
        val tireW = (wr * 0.72f).coerceIn(0.20f, 0.34f)
        val rimR = wr * 0.66f
        tireB.wheelCylinderX(0f, 0f, 0f, wr, tireW, 24)
        rimB.cylinderX(0f, 0f, 0f, rimR * 0.32f, tireW * 1.03f, 16) // hub
        rimB.wheelRingX(0f, 0f, 0f, rimR, rimR * 0.84f, tireW * 1.02f, 24) // outer barrel
        // 5 sculpted alloy spokes on both wheel faces
        for (s in 0 until 5) {
            val a = s * (2f * PI.toFloat() / 5f)
            val cy = cos(a) * rimR * 0.48f
            val cz = sin(a) * rimR * 0.48f
            rimB.spokeX(0f, cy, cz, tireW * 1.00f, rimR * 0.72f, 0.055f, a)
        }

        body = bodyB.build()
        glass = glassB.build()
        trim = trimB.build()
        headlights = headB.build()
        taillights = tailB.build()
        spoiler = spoilerB.build()
        bodyKit = kitB.build()
        tire = tireB.build()
        rim = rimB.build()

        wheelPositions = arrayOf(
            floatArrayOf(-trackHalf, wr, zFront, 1f),
            floatArrayOf(trackHalf, wr, zFront, 1f),
            floatArrayOf(-trackHalf, wr, zRear, 0f),
            floatArrayOf(trackHalf, wr, zRear, 0f)
        )

        totalTriangles = (body.vertexCount + glass.vertexCount + trim.vertexCount +
            headlights.vertexCount + taillights.vertexCount + spoiler.vertexCount +
            bodyKit.vertexCount + (tire.vertexCount + rim.vertexCount) * 4) / 3
    }

    fun upload() {
        body.upload(); glass.upload(); trim.upload()
        headlights.upload(); taillights.upload()
        spoiler.upload(); bodyKit.upload()
        tire.upload(); rim.upload()
    }

    fun release() {
        body.release(); glass.release(); trim.release()
        headlights.release(); taillights.release()
        spoiler.release(); bodyKit.release()
        tire.release(); rim.release()
    }

    private fun detectStyle(s: VehicleSpec): CarBodyStyle {
        val n = s.id.lowercase()
        return when {
            n.contains("patrol") || n.contains("land_cruiser") || n.contains("aria") ||
                n.contains("kmc_k7") || n.contains("fidelity") || n.contains("dignity") -> CarBodyStyle.SUV
            n.contains("zamyad") || n.contains("arisun") || n.contains("kmc_t8") || n.contains("capra") -> CarBodyStyle.PICKUP
            n.contains("206") || n.contains("207") || n.contains("quick") || n.contains("atlas") ||
                n.contains("sandero") -> CarBodyStyle.HATCHBACK
            n.contains("aventador") || n.contains("huracan") || n.contains("488") || n.contains("f8") ||
                n.contains("720s") || n.contains("chiron") || n.contains("jesko") || n.contains("gt3") -> CarBodyStyle.SUPERCAR
            n.contains("m2") || n.contains("m4") || n.contains("m8") || n.contains("amg") ||
                n.contains("gtr") || n.contains("supra") || n.contains("mustang") ||
                n.contains("camaro") || n.contains("challenger") -> CarBodyStyle.COUPE
            else -> CarBodyStyle.SEDAN
        }
    }

    private fun profileHeight(t: Float, H: Float, hoodH: Float, clear: Float, style: CarBodyStyle): Float {
        if (t < 0.04f) return clear + (hoodH * 0.86f - clear) * (t / 0.04f)
        if (t > 0.96f) return clear + (hoodH * 0.72f - clear) * ((1f - t) / 0.04f)
        return when (style) {
            CarBodyStyle.SEDAN -> when {
                t < 0.22f -> hoodH * 0.94f
                t < 0.34f -> lerp(hoodH * 0.94f, H, (t - 0.22f) / 0.12f)
                t < 0.56f -> H
                t < 0.68f -> lerp(H, hoodH * 0.96f, (t - 0.56f) / 0.12f)
                else -> lerp(hoodH * 0.96f, hoodH * 0.74f, (t - 0.68f) / 0.28f)
            }
            CarBodyStyle.HATCHBACK -> when {
                t < 0.16f -> lerp(hoodH * 0.95f, H * 0.96f, (t - 0.04f) / 0.12f)
                t < 0.58f -> H
                t < 0.70f -> lerp(H, hoodH * 0.96f, (t - 0.58f) / 0.12f)
                else -> lerp(hoodH * 0.96f, hoodH * 0.74f, (t - 0.70f) / 0.26f)
            }
            CarBodyStyle.SUV -> when {
                t < 0.12f -> lerp(hoodH * 0.96f, H * 0.98f, (t - 0.04f) / 0.08f)
                t < 0.62f -> H
                t < 0.72f -> lerp(H, hoodH * 0.98f, (t - 0.62f) / 0.10f)
                else -> lerp(hoodH * 0.98f, hoodH * 0.86f, (t - 0.72f) / 0.24f)
            }
            CarBodyStyle.PICKUP -> when {
                t < 0.42f -> hoodH * 0.94f
                t < 0.48f -> lerp(hoodH * 0.94f, H, (t - 0.42f) / 0.06f)
                t < 0.66f -> H
                t < 0.76f -> lerp(H, hoodH * 0.98f, (t - 0.66f) / 0.10f)
                else -> lerp(hoodH * 0.98f, hoodH * 0.86f, (t - 0.76f) / 0.20f)
            }
            CarBodyStyle.COUPE -> when {
                t < 0.18f -> hoodH * 0.92f
                t < 0.36f -> lerp(hoodH * 0.92f, H, (t - 0.18f) / 0.18f)
                t < 0.54f -> H
                t < 0.68f -> lerp(H, hoodH * 0.92f, (t - 0.54f) / 0.14f)
                else -> lerp(hoodH * 0.92f, hoodH * 0.68f, (t - 0.68f) / 0.28f)
            }
            CarBodyStyle.SUPERCAR -> when {
                t < 0.24f -> hoodH * 0.96f
                t < 0.42f -> lerp(hoodH * 0.96f, H, (t - 0.24f) / 0.18f)
                t < 0.56f -> H
                t < 0.72f -> lerp(H, hoodH * 0.88f, (t - 0.56f) / 0.16f)
                else -> lerp(hoodH * 0.88f, hoodH * 0.58f, (t - 0.72f) / 0.24f)
            }
        }
    }

    private fun capRing(b: Builder, ring: FloatArray, flip: Boolean) {
        var cx = 0f; var cy = 0f; var cz = 0f
        for (k in 0 until 10) { cx += ring[k * 3]; cy += ring[k * 3 + 1]; cz += ring[k * 3 + 2] }
        cx /= 10f; cy /= 10f; cz /= 10f
        val nz = if (flip) -1f else 1f
        for (k in 0 until 10) {
            val kn = (k + 1) % 10
            if (flip) {
                b.triN(cx, cy, cz, ring[kn * 3], ring[kn * 3 + 1], ring[kn * 3 + 2], ring[k * 3], ring[k * 3 + 1], ring[k * 3 + 2], 0f, 0f, nz)
            } else {
                b.triN(cx, cy, cz, ring[k * 3], ring[k * 3 + 1], ring[k * 3 + 2], ring[kn * 3], ring[kn * 3 + 1], ring[kn * 3 + 2], 0f, 0f, nz)
            }
        }
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    private class Builder {
        private val v = ArrayList<Float>(1024)

        private fun push(px: Float, py: Float, pz: Float, nx: Float, ny: Float, nz: Float, u: Float, vt: Float) {
            v.add(px); v.add(py); v.add(pz)
            v.add(nx); v.add(ny); v.add(nz)
            v.add(u); v.add(vt)
            v.add(1f); v.add(1f); v.add(1f)
        }

        fun triN(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, x2: Float, y2: Float, z2: Float, nx: Float, ny: Float, nz: Float) {
            push(x0, y0, z0, nx, ny, nz, 0f, 0f)
            push(x1, y1, z1, nx, ny, nz, 1f, 0f)
            push(x2, y2, z2, nx, ny, nz, 0.5f, 1f)
        }

        fun quad(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, x2: Float, y2: Float, z2: Float, x3: Float, y3: Float, z3: Float) {
            quadSmooth(x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3, 0f, 0f, 1f, 1f)
        }

        fun quadSmooth(
            x0: Float, y0: Float, z0: Float,
            x1: Float, y1: Float, z1: Float,
            x2: Float, y2: Float, z2: Float,
            x3: Float, y3: Float, z3: Float,
            u0: Float, v0: Float, u1: Float, v1: Float
        ) {
            val ux = x1 - x0; val uy = y1 - y0; val uz = z1 - z0
            val vx = x2 - x0; val vy = y2 - y0; val vz = z2 - z0
            var nx = uy * vz - uz * vy; var ny = uz * vx - ux * vz; var nz = ux * vy - uy * vx
            val l = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
            nx /= l; ny /= l; nz /= l
            push(x0, y0, z0, nx, ny, nz, u0, v0)
            push(x1, y1, z1, nx, ny, nz, u1, v0)
            push(x2, y2, z2, nx, ny, nz, u1, v1)
            push(x0, y0, z0, nx, ny, nz, u0, v0)
            push(x2, y2, z2, nx, ny, nz, u1, v1)
            push(x3, y3, z3, nx, ny, nz, u0, v1)
        }

        fun box(cx: Float, cy: Float, cz: Float, sx: Float, sy: Float, sz: Float) {
            val hx = sx * 0.5f; val hy = sy * 0.5f; val hz = sz * 0.5f
            val x0 = cx - hx; val x1 = cx + hx
            val y0 = cy - hy; val y1 = cy + hy
            val z0 = cz - hz; val z1 = cz + hz
            quad(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1)
            quad(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0)
            quad(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0)
            quad(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1)
            quad(x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0)
            quad(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1)
        }

        fun spokeX(cx: Float, cy: Float, cz: Float, width: Float, length: Float, thick: Float, angle: Float) {
            val hw = width * 0.5f
            val hl = length * 0.5f
            val ht = thick * 0.5f
            val ca = cos(angle); val sa = sin(angle)
            fun p(x: Float, ly: Float, lz: Float) = floatArrayOf(cx + x, cy + ly * ca - lz * sa, cz + ly * sa + lz * ca)
            val a = p(-hw, -hl, -ht); val b = p(-hw, hl, -ht); val c = p(-hw, hl, ht); val d = p(-hw, -hl, ht)
            val e = p(hw, -hl, -ht); val f = p(hw, hl, -ht); val g = p(hw, hl, ht); val h = p(hw, -hl, ht)
            quad(e[0], e[1], e[2], f[0], f[1], f[2], g[0], g[1], g[2], h[0], h[1], h[2])
            quad(b[0], b[1], b[2], a[0], a[1], a[2], d[0], d[1], d[2], c[0], c[1], c[2])
            quad(a[0], a[1], a[2], b[0], b[1], b[2], f[0], f[1], f[2], e[0], e[1], e[2])
            quad(c[0], c[1], c[2], d[0], d[1], d[2], h[0], h[1], h[2], g[0], g[1], g[2])
        }

        fun cylinderZ(cx: Float, cy: Float, cz: Float, r: Float, len: Float, segs: Int) {
            val hl = len * 0.5f
            for (i in 0 until segs) {
                val a0 = (i.toFloat() / segs) * 2f * PI.toFloat()
                val a1 = ((i + 1).toFloat() / segs) * 2f * PI.toFloat()
                val x0 = cx + cos(a0) * r; val y0 = cy + sin(a0) * r
                val x1 = cx + cos(a1) * r; val y1 = cy + sin(a1) * r
                quad(x0, y0, cz - hl, x1, y1, cz - hl, x1, y1, cz + hl, x0, y0, cz + hl)
            }
        }

        fun cylinderX(cx: Float, cy: Float, cz: Float, r: Float, w: Float, segs: Int) {
            val hw = w * 0.5f
            for (i in 0 until segs) {
                val a0 = (i.toFloat() / segs) * 2f * PI.toFloat()
                val a1 = ((i + 1).toFloat() / segs) * 2f * PI.toFloat()
                val y0 = cy + cos(a0) * r; val z0 = cz + sin(a0) * r
                val y1 = cy + cos(a1) * r; val z1 = cz + sin(a1) * r
                quad(cx - hw, y0, z0, cx + hw, y0, z0, cx + hw, y1, z1, cx - hw, y1, z1)
                triN(cx + hw, cy, cz, cx + hw, y0, z0, cx + hw, y1, z1, 1f, 0f, 0f)
                triN(cx - hw, cy, cz, cx - hw, y1, z1, cx - hw, y0, z0, -1f, 0f, 0f)
            }
        }

        fun wheelCylinderX(cx: Float, cy: Float, cz: Float, r: Float, w: Float, segs: Int) {
            val hw = w * 0.5f
            val rIn = r * 0.66f
            for (i in 0 until segs) {
                val a0 = (i.toFloat() / segs) * 2f * PI.toFloat()
                val a1 = ((i + 1).toFloat() / segs) * 2f * PI.toFloat()
                val c0 = cos(a0); val s0 = sin(a0)
                val c1 = cos(a1); val s1 = sin(a1)
                // Tread
                quad(cx - hw, cy + c0 * r, cz + s0 * r, cx + hw, cy + c0 * r, cz + s0 * r, cx + hw, cy + c1 * r, cz + s1 * r, cx - hw, cy + c1 * r, cz + s1 * r)
                // Outer & inner sidewalls
                quad(cx + hw, cy + c0 * rIn, cz + s0 * rIn, cx + hw, cy + c0 * r, cz + s0 * r, cx + hw, cy + c1 * r, cz + s1 * r, cx + hw, cy + c1 * rIn, cz + s1 * rIn)
                quad(cx - hw, cy + c0 * r, cz + s0 * r, cx - hw, cy + c0 * rIn, cz + s0 * rIn, cx - hw, cy + c1 * rIn, cz + s1 * rIn, cx - hw, cy + c1 * r, cz + s1 * r)
            }
        }

        fun wheelRingX(cx: Float, cy: Float, cz: Float, rOut: Float, rIn: Float, w: Float, segs: Int) {
            val hw = w * 0.5f
            for (i in 0 until segs) {
                val a0 = (i.toFloat() / segs) * 2f * PI.toFloat()
                val a1 = ((i + 1).toFloat() / segs) * 2f * PI.toFloat()
                val c0 = cos(a0); val s0 = sin(a0)
                val c1 = cos(a1); val s1 = sin(a1)
                quad(cx + hw, cy + c0 * rIn, cz + s0 * rIn, cx + hw, cy + c0 * rOut, cz + s0 * rOut, cx + hw, cy + c1 * rOut, cz + s1 * rOut, cx + hw, cy + c1 * rIn, cz + s1 * rIn)
                quad(cx - hw, cy + c0 * rOut, cz + s0 * rOut, cx - hw, cy + c0 * rIn, cz + s0 * rIn, cx - hw, cy + c1 * rIn, cz + s1 * rIn, cx - hw, cy + c1 * rOut, cz + s1 * rOut)
            }
        }

        fun build(): CarPartMesh {
            val arr = v.toFloatArray()
            return CarPartMesh(arr, arr.size / 11)
        }
    }
}
