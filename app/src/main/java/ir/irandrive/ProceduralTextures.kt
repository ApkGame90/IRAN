package ir.irandrive

import android.graphics.Bitmap
import android.graphics.Color
import android.opengl.GLES30
import android.opengl.GLUtils
import kotlin.math.*

data class MaterialTextures(
    val albedoId: Int,
    val normalId: Int,
    val roughMetalId: Int
)

object ProceduralTextures {
    private val createdIds = ArrayList<Int>()

    lateinit var asphalt: MaterialTextures; private set
    lateinit var desert: MaterialTextures; private set
    lateinit var grass: MaterialTextures; private set
    lateinit var sidewalk: MaterialTextures; private set
    lateinit var water: MaterialTextures; private set
    lateinit var persianBrick: MaterialTextures; private set
    lateinit var isfahanTile: MaterialTextures; private set
    lateinit var rock: MaterialTextures; private set

    private const val GL_TEXTURE_MAX_ANISOTROPY_EXT = 0x84FE
    private const val GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT = 0x84FF

    fun createAll(size: Int, anisotropy: Float) {
        release()
        val s = size.coerceIn(128, 512)
        asphalt = buildAsphalt(s, anisotropy)
        desert = buildDesert(s, anisotropy)
        grass = buildGrass(s, anisotropy)
        sidewalk = buildSidewalk(s, anisotropy)
        water = buildWater(s, anisotropy)
        persianBrick = buildBrick(s, anisotropy, turquoise = false)
        isfahanTile = buildBrick(s, anisotropy, turquoise = true)
        rock = buildRock(s, anisotropy)
    }

    fun release() {
        if (createdIds.isNotEmpty()) {
            val arr = createdIds.toIntArray()
            GLES30.glDeleteTextures(arr.size, arr, 0)
            createdIds.clear()
        }
    }

    private fun uploadBitmap(bmp: Bitmap, anisotropy: Float): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        val id = ids[0]
        createdIds.add(id)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT)
        if (anisotropy > 1f) {
            val ext = GLES30.glGetString(GLES30.GL_EXTENSIONS) ?: ""
            if (ext.contains("GL_EXT_texture_filter_anisotropic")) {
                val maxArr = FloatArray(1)
                GLES30.glGetFloatv(GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT, maxArr, 0)
                GLES30.glTexParameterf(GLES30.GL_TEXTURE_2D, GL_TEXTURE_MAX_ANISOTROPY_EXT, min(anisotropy, max(1f, maxArr[0])))
            }
        }
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        bmp.recycle()
        return id
    }

    private fun hash(x: Int, y: Int, seed: Int): Float {
        var n = x * 374761393 + y * 668265263 + seed * 1442695041
        n = (n xor (n shr 13)) * 1274126177
        return ((n xor (n shr 16)) and 0x7fffffff) / 2147483647f
    }

    // Smooth tileable value noise + 4-octave fBM for seamless asphalt & dirt textures
    private fun tileNoise(x: Float, y: Float, period: Int, seed: Int): Float {
        val x0 = floor(x).toInt()
        val y0 = floor(y).toInt()
        val fx = x - x0
        val fy = y - y0
        val ux = fx * fx * (3f - 2f * fx)
        val uy = fy * fy * (3f - 2f * fy)
        val ix0 = ((x0 % period) + period) % period
        val iy0 = ((y0 % period) + period) % period
        val ix1 = (ix0 + 1) % period
        val iy1 = (iy0 + 1) % period
        val a = hash(ix0, iy0, seed)
        val b = hash(ix1, iy0, seed)
        val c = hash(ix0, iy1, seed)
        val d = hash(ix1, iy1, seed)
        return (a + (b - a) * ux) + ((c + (d - c) * ux) - (a + (b - a) * ux)) * uy
    }

    private fun tileFbm(u: Float, v: Float, baseFreq: Int, seed: Int): Float {
        var sum = 0f
        var amp = 0.5f
        var freq = baseFreq
        var norm = 0f
        for (o in 0 until 4) {
            sum += tileNoise(u * freq, v * freq, freq, seed + o * 31) * amp
            norm += amp
            freq *= 2
            amp *= 0.5f
        }
        return if (norm > 0f) sum / norm else 0f
    }

    private fun buildNormalFromHeight(h: FloatArray, size: Int, strength: Float): Bitmap {
        val px = IntArray(size * size)
        for (y in 0 until size) {
            val ym = (y - 1 + size) % size
            val yp = (y + 1) % size
            for (x in 0 until size) {
                val xm = (x - 1 + size) % size
                val xp = (x + 1) % size
                val dx = (h[y * size + xp] - h[y * size + xm]) * strength
                val dy = (h[yp * size + x] - h[ym * size + x]) * strength
                val len = sqrt(dx * dx + dy * dy + 1f)
                val nx = ((-dx / len) * 0.5f + 0.5f).coerceIn(0f, 1f)
                val ny = ((-dy / len) * 0.5f + 0.5f).coerceIn(0f, 1f)
                val nz = ((1f / len) * 0.5f + 0.5f).coerceIn(0f, 1f)
                px[y * size + x] = Color.rgb((nx * 255).toInt(), (ny * 255).toInt(), (nz * 255).toInt())
            }
        }
        return Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888)
    }

    private fun buildAsphalt(s: Int, aniso: Float): MaterialTextures {
        val alb = IntArray(s * s)
        val mr = IntArray(s * s)
        val ht = FloatArray(s * s)
        for (y in 0 until s) {
            val v = y.toFloat() / s
            for (x in 0 until s) {
                val u = x.toFloat() / s
                val fbm = tileFbm(u, v, 4, 11) - 0.5f
                val aggregate = hash(x, y, 17) * 0.16f - 0.08f
                val stoneSpeck = if (hash(x, y, 29) > 0.965f) 0.10f else 0f
                // Hairline tar/crack pattern
                val crackField = abs(tileFbm(u, v, 6, 43) - 0.5f)
                val crack = if (crackField < 0.012f && fbm > 0.02f) 0.07f else 0f
                // Subtle worn tire tracks along the two lanes
                val trackL = exp(-((u - 0.25f) * (u - 0.25f)) / 0.008f) * 0.05f
                val trackR = exp(-((u - 0.75f) * (u - 0.75f)) / 0.008f) * 0.05f
                val base = (0.19f + fbm * 0.12f + aggregate + stoneSpeck - crack - trackL - trackR).coerceIn(0.06f, 0.46f)
                var r = base; var g = base; var b = base * 1.04f
                var rough = (0.86f - (trackL + trackR) * 2.6f + aggregate * 0.6f + fbm * 0.18f).coerceIn(0.42f, 0.98f)

                // Solid edge lines
                if (u < 0.032f || u > 0.968f) {
                    r = 0.88f; g = 0.87f; b = 0.82f; rough = 0.62f
                }
                // Dashed Persian highway center line
                val dash = (v * 2f) % 1f
                if (abs(u - 0.5f) < 0.012f && dash < 0.48f) {
                    r = 0.92f; g = 0.86f; b = 0.68f; rough = 0.58f
                }
                // Puddle basin mask stored in R channel (0 = dry asphalt, 1 = standing puddle)
                val basin = tileFbm(u, v, 3, 73)
                val puddleEdge = ((basin - 0.50f) * 6.5f).coerceIn(0f, 1f)
                // Keep puddles out of raised center crown and edge paint lines
                val inLane = if (u > 0.05f && u < 0.95f && abs(u - 0.5f) > 0.04f) 1f else 0.15f
                val puddleMask = (puddleEdge * inLane).coerceIn(0f, 1f)
                ht[y * s + x] = (base * 1.8f + aggregate * 0.7f) * (1f - puddleMask * 0.55f)
                alb[y * s + x] = Color.rgb((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt())
                mr[y * s + x] = Color.rgb((puddleMask * 255).toInt(), (rough * 255).toInt(), 0)
            }
        }
        val aId = uploadBitmap(Bitmap.createBitmap(alb, s, s, Bitmap.Config.ARGB_8888), aniso)
        val nId = uploadBitmap(buildNormalFromHeight(ht, s, 4.5f), aniso)
        val mId = uploadBitmap(Bitmap.createBitmap(mr, s, s, Bitmap.Config.ARGB_8888), aniso)
        return MaterialTextures(aId, nId, mId)
    }

    private fun buildDesert(s: Int, aniso: Float): MaterialTextures {
        val alb = IntArray(s * s)
        val mr = IntArray(s * s)
        val ht = FloatArray(s * s)
        for (y in 0 until s) {
            val v = y.toFloat() / s
            for (x in 0 until s) {
                val u = x.toFloat() / s
                val fbm = tileFbm(u, v, 4, 23)
                val ripple = sin((u * 10f + v * 3f + fbm * 2.2f) * PI).toFloat() * 0.5f + 0.5f
                val grit = hash(x, y, 53) * 0.12f - 0.06f
                val pebble = if (hash(x, y, 67) > 0.975f) -0.14f else 0f
                val lum = (0.66f + fbm * 0.22f + ripple * 0.10f + grit + pebble).coerceIn(0.32f, 0.94f)
                ht[y * s + x] = fbm * 0.55f + ripple * 0.35f + grit * 0.8f - pebble * 0.5f
                alb[y * s + x] = Color.rgb((lum * 238).toInt(), (lum * 194).toInt(), (lum * 134).toInt())
                mr[y * s + x] = Color.rgb(0, ((0.93f - ripple * 0.09f + grit * 0.3f).coerceIn(0.65f, 0.99f) * 255).toInt(), 0)
            }
        }
        return MaterialTextures(
            uploadBitmap(Bitmap.createBitmap(alb, s, s, Bitmap.Config.ARGB_8888), aniso),
            uploadBitmap(buildNormalFromHeight(ht, s, 3.6f), aniso),
            uploadBitmap(Bitmap.createBitmap(mr, s, s, Bitmap.Config.ARGB_8888), aniso)
        )
    }

    private fun buildGrass(s: Int, aniso: Float): MaterialTextures {
        val alb = IntArray(s * s)
        val mr = IntArray(s * s)
        val ht = FloatArray(s * s)
        for (y in 0 until s) for (x in 0 until s) {
            val u = x.toFloat() / s; val v = y.toFloat() / s
            val fbm = tileFbm(u, v, 4, 47)
            val dirtMix = ((fbm - 0.52f) * 2.2f).coerceIn(0f, 1f)
            val blade = hash(x, y, 61) * 0.16f - 0.08f
            val grR = 0.18f + fbm * 0.12f + blade * 0.45f
            val grG = 0.36f + fbm * 0.22f + blade * 0.65f
            val grB = 0.12f + fbm * 0.08f + blade * 0.25f
            val drR = 0.42f + blade * 0.35f
            val drG = 0.33f + blade * 0.28f
            val drB = 0.21f + blade * 0.20f
            val r = (grR * (1f - dirtMix * 0.55f) + drR * (dirtMix * 0.55f)).coerceIn(0.08f, 0.58f)
            val g = (grG * (1f - dirtMix * 0.55f) + drG * (dirtMix * 0.55f)).coerceIn(0.14f, 0.68f)
            val b = (grB * (1f - dirtMix * 0.55f) + drB * (dirtMix * 0.55f)).coerceIn(0.06f, 0.38f)
            ht[y * s + x] = fbm * 0.8f + blade
            alb[y * s + x] = Color.rgb((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt())
            mr[y * s + x] = Color.rgb(0, (0.88f * 255).toInt(), 0)
        }
        return MaterialTextures(
            uploadBitmap(Bitmap.createBitmap(alb, s, s, Bitmap.Config.ARGB_8888), aniso),
            uploadBitmap(buildNormalFromHeight(ht, s, 4.0f), aniso),
            uploadBitmap(Bitmap.createBitmap(mr, s, s, Bitmap.Config.ARGB_8888), aniso)
        )
    }

    private fun buildSidewalk(s: Int, aniso: Float): MaterialTextures {
        val alb = IntArray(s * s)
        val mr = IntArray(s * s)
        val ht = FloatArray(s * s)
        for (y in 0 until s) for (x in 0 until s) {
            val n = hash(x, y, 71) * 0.07f
            val seam = ((x % (s / 4)) < 2) || ((y % (s / 4)) < 2)
            val base = if (seam) 0.38f else (0.62f + n)
            ht[y * s + x] = if (seam) 0.1f else 0.7f + n
            alb[y * s + x] = Color.rgb((base * 240).toInt().coerceIn(0, 255), (base * 234).toInt().coerceIn(0, 255), (base * 222).toInt().coerceIn(0, 255))
            mr[y * s + x] = Color.rgb(0, (0.82f * 255).toInt(), 0)
        }
        return MaterialTextures(
            uploadBitmap(Bitmap.createBitmap(alb, s, s, Bitmap.Config.ARGB_8888), aniso),
            uploadBitmap(buildNormalFromHeight(ht, s, 3.0f), aniso),
            uploadBitmap(Bitmap.createBitmap(mr, s, s, Bitmap.Config.ARGB_8888), aniso)
        )
    }

    private fun buildWater(s: Int, aniso: Float): MaterialTextures {
        val alb = IntArray(s * s)
        val mr = IntArray(s * s)
        val ht = FloatArray(s * s)
        for (y in 0 until s) {
            val v = y.toFloat() / s
            for (x in 0 until s) {
                val u = x.toFloat() / s
                val w1 = sin((u * 8f + v * 6f) * PI).toFloat() * 0.5f + 0.5f
                val w2 = cos((u * 12f - v * 10f) * PI).toFloat() * 0.5f + 0.5f
                val h = (w1 * 0.55f + w2 * 0.45f)
                ht[y * s + x] = h
                val r = (0.04f + h * 0.06f)
                val g = (0.24f + h * 0.16f)
                val b = (0.38f + h * 0.22f)
                alb[y * s + x] = Color.rgb((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt())
                mr[y * s + x] = Color.rgb(0, (0.10f * 255).toInt(), (0.12f * 255).toInt())
            }
        }
        return MaterialTextures(
            uploadBitmap(Bitmap.createBitmap(alb, s, s, Bitmap.Config.ARGB_8888), aniso),
            uploadBitmap(buildNormalFromHeight(ht, s, 4.0f), aniso),
            uploadBitmap(Bitmap.createBitmap(mr, s, s, Bitmap.Config.ARGB_8888), aniso)
        )
    }

    private fun buildBrick(s: Int, aniso: Float, turquoise: Boolean): MaterialTextures {
        val alb = IntArray(s * s)
        val mr = IntArray(s * s)
        val ht = FloatArray(s * s)
        val rowH = s / 8
        val brickW = s / 4
        for (y in 0 until s) {
            val row = y / rowH
            val shift = if (row % 2 == 0) 0 else brickW / 2
            for (x in 0 until s) {
                val bx = (x + shift) % brickW
                val by = y % rowH
                val mortar = bx < 2 || by < 2
                val n = hash(x / 2, y / 2, if (turquoise) 99 else 55) * 0.08f
                ht[y * s + x] = if (mortar) 0.15f else 0.8f + n
                if (turquoise && !mortar && ((row + (x + shift) / brickW) % 3 == 0)) {
                    alb[y * s + x] = Color.rgb((24 + n * 40).toInt(), (160 + n * 45).toInt(), (176 + n * 50).toInt().coerceAtMost(255))
                    mr[y * s + x] = Color.rgb(0, (0.28f * 255).toInt(), (0.10f * 255).toInt())
                } else if (mortar) {
                    alb[y * s + x] = Color.rgb(168, 152, 130)
                    mr[y * s + x] = Color.rgb(0, (0.94f * 255).toInt(), 0)
                } else {
                    val r = (0.76f + n).coerceIn(0f, 1f)
                    val g = (0.61f + n * 0.8f).coerceIn(0f, 1f)
                    val b = (0.43f + n * 0.6f).coerceIn(0f, 1f)
                    alb[y * s + x] = Color.rgb((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt())
                    mr[y * s + x] = Color.rgb(0, (0.84f * 255).toInt(), 0)
                }
            }
        }
        return MaterialTextures(
            uploadBitmap(Bitmap.createBitmap(alb, s, s, Bitmap.Config.ARGB_8888), aniso),
            uploadBitmap(buildNormalFromHeight(ht, s, 3.8f), aniso),
            uploadBitmap(Bitmap.createBitmap(mr, s, s, Bitmap.Config.ARGB_8888), aniso)
        )
    }

    private fun buildRock(s: Int, aniso: Float): MaterialTextures {
        val alb = IntArray(s * s)
        val mr = IntArray(s * s)
        val ht = FloatArray(s * s)
        for (y in 0 until s) {
            val v = y.toFloat() / s
            for (x in 0 until s) {
                val u = x.toFloat() / s
                val fbm = tileFbm(u, v, 4, 83)
                val detail = tileFbm(u, v, 8, 107)
                // Horizontal sandstone/limestone strata warped by fBM
                val strata = sin((v * 14f + fbm * 2.8f) * PI).toFloat() * 0.5f + 0.5f
                // Deep ridged fracture cracks (primary & secondary intersecting fissures)
                val r1 = abs(tileFbm(u + fbm * 0.15f, v, 4, 131) - 0.5f)
                val r2 = abs(tileFbm(u, v + detail * 0.12f, 6, 157) - 0.5f)
                val crack1 = (1f - (r1 / 0.045f).coerceIn(0f, 1f))
                val crack2 = (1f - (r2 / 0.032f).coerceIn(0f, 1f)) * 0.72f
                val crack = max(crack1, crack2)
                val grit = hash(x, y, 173) * 0.14f - 0.07f

                // Carve deep heightfield crevices for crisp normal-map depth
                val h = (0.55f + strata * 0.25f + (fbm - 0.5f) * 0.35f + (detail - 0.5f) * 0.20f - crack * 0.78f + grit * 0.5f)
                    .coerceIn(0f, 1.2f)
                ht[y * s + x] = h

                // Darken crevices (baked AO) while keeping warm stone highlights
                val ao = (1f - crack * 0.62f).coerceIn(0.28f, 1f)
                val shade = ((0.64f + strata * 0.22f + (detail - 0.5f) * 0.20f + grit) * ao).coerceIn(0.18f, 1.0f)
                alb[y * s + x] = Color.rgb(
                    (shade * 232).toInt().coerceIn(0, 255),
                    (shade * 204).toInt().coerceIn(0, 255),
                    (shade * 176).toInt().coerceIn(0, 255)
                )
                val rough = (0.76f + crack * 0.22f - strata * 0.12f + grit * 0.3f).coerceIn(0.52f, 0.99f)
                mr[y * s + x] = Color.rgb(0, (rough * 255).toInt(), 0)
            }
        }
        return MaterialTextures(
            uploadBitmap(Bitmap.createBitmap(alb, s, s, Bitmap.Config.ARGB_8888), aniso),
            uploadBitmap(buildNormalFromHeight(ht, s, 6.8f), aniso),
            uploadBitmap(Bitmap.createBitmap(mr, s, s, Bitmap.Config.ARGB_8888), aniso)
        )
    }
}
