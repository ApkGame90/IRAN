package ir.irandrive

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

enum class Biome(
    val displayFa: String,
    val offRoadSurface: SurfaceType,
    val fogBias: Float,
    val hasWater: Boolean,
    val hasSidewalks: Boolean
) {
    TEHRAN("تهران", SurfaceType.DIRT, 1.15f, false, true),
    NORTHERN_IRAN("شمال ایران", SurfaceType.GRASS, 1.35f, false, false),
    IRANIAN_FOREST("جنگل هیرکانی", SurfaceType.GRASS, 1.45f, false, false),
    MOUNTAIN_ROAD("جاده کوهستانی", SurfaceType.DIRT, 1.10f, false, false),
    DESERT("کویر مرکزی", SurfaceType.SAND, 0.85f, false, false),
    ISFAHAN("اصفهان تاریخی", SurfaceType.DIRT, 0.95f, false, true),
    SHIRAZ("شیراز و باغ‌ها", SurfaceType.GRASS, 0.95f, false, true),
    COASTAL_HIGHWAY("جاده ساحلی", SurfaceType.SAND, 1.05f, true, true);

    fun next(): Biome = values()[(ordinal + 1) % values().size]
}

enum class MatKind {
    ROAD, GROUND, SIDEWALK, WATER, ROCK, FOLIAGE, TRUNK, BRICK, TURQUOISE, METAL, LIGHT_BULB
}

class MeshBatch(val kind: MatKind) {
    private val data = ArrayList<Float>(1024)
    var vertexCount = 0
        private set
    private var vbo = 0

    fun clear() {
        data.clear()
        vertexCount = 0
    }

    private fun pushVert(
        px: Float, py: Float, pz: Float,
        nx: Float, ny: Float, nz: Float,
        u: Float, v: Float,
        r: Float, g: Float, b: Float
    ) {
        data.add(px); data.add(py); data.add(pz)
        data.add(nx); data.add(ny); data.add(nz)
        data.add(u); data.add(v)
        data.add(r); data.add(g); data.add(b)
    }

    fun tri(
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        u0: Float, v0: Float, u1: Float, v1: Float, u2: Float, v2: Float,
        r: Float, g: Float, b: Float
    ) {
        val ux = x1 - x0; val uy = y1 - y0; val uz = z1 - z0
        val vx = x2 - x0; val vy = y2 - y0; val vz = z2 - z0
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val l = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
        nx /= l; ny /= l; nz /= l
        pushVert(x0, y0, z0, nx, ny, nz, u0, v0, r, g, b)
        pushVert(x1, y1, z1, nx, ny, nz, u1, v1, r, g, b)
        pushVert(x2, y2, z2, nx, ny, nz, u2, v2, r, g, b)
        vertexCount += 3
    }

    fun quadUp(x0: Float, z0: Float, x1: Float, z1: Float, y: Float, uTile: Float, vTile: Float, r: Float, g: Float, b: Float) {
        pushVert(x0, y, z0, 0f, 1f, 0f, 0f, 0f, r, g, b)
        pushVert(x0, y, z1, 0f, 1f, 0f, 0f, vTile, r, g, b)
        pushVert(x1, y, z1, 0f, 1f, 0f, uTile, vTile, r, g, b)
        pushVert(x0, y, z0, 0f, 1f, 0f, 0f, 0f, r, g, b)
        pushVert(x1, y, z1, 0f, 1f, 0f, uTile, vTile, r, g, b)
        pushVert(x1, y, z0, 0f, 1f, 0f, uTile, 0f, r, g, b)
        vertexCount += 6
    }

    fun box(cx: Float, by: Float, cz: Float, sx: Float, sy: Float, sz: Float, r: Float, g: Float, b: Float) {
        val hx = sx * 0.5f; val hz = sz * 0.5f
        val x0 = cx - hx; val x1 = cx + hx
        val y0 = by; val y1 = by + sy
        val z0 = cz - hz; val z1 = cz + hz
        val ut = max(1f, sx * 0.25f); val vt = max(1f, sy * 0.25f)
        // Slightly darker shade on side faces for subtle baked corner AO separation
        val sideAO = 0.88f
        // Front (+Z)
        tri(x0, y0, z1, x1, y0, z1, x1, y1, z1, 0f, 0f, ut, 0f, ut, vt, r, g, b)
        tri(x0, y0, z1, x1, y1, z1, x0, y1, z1, 0f, 0f, ut, vt, 0f, vt, r, g, b)
        // Back (-Z)
        tri(x1, y0, z0, x0, y0, z0, x0, y1, z0, 0f, 0f, ut, 0f, ut, vt, r * 0.94f, g * 0.94f, b * 0.94f)
        tri(x1, y0, z0, x0, y1, z0, x1, y1, z0, 0f, 0f, ut, vt, 0f, vt, r * 0.94f, g * 0.94f, b * 0.94f)
        // Left (-X)
        tri(x0, y0, z0, x0, y0, z1, x0, y1, z1, 0f, 0f, max(1f, sz * 0.25f), 0f, max(1f, sz * 0.25f), vt, r * sideAO, g * sideAO, b * sideAO)
        tri(x0, y0, z0, x0, y1, z1, x0, y1, z0, 0f, 0f, max(1f, sz * 0.25f), vt, 0f, vt, r * sideAO, g * sideAO, b * sideAO)
        // Right (+X)
        tri(x1, y0, z1, x1, y0, z0, x1, y1, z0, 0f, 0f, max(1f, sz * 0.25f), 0f, max(1f, sz * 0.25f), vt, r * sideAO, g * sideAO, b * sideAO)
        tri(x1, y0, z1, x1, y1, z0, x1, y1, z1, 0f, 0f, max(1f, sz * 0.25f), vt, 0f, vt, r * sideAO, g * sideAO, b * sideAO)
        // Top (+Y)
        quadUp(x0, z0, x1, z1, y1, ut, max(1f, sz * 0.25f), r * 1.05f, g * 1.05f, b * 1.05f)
    }

    fun pyramid(cx: Float, by: Float, cz: Float, baseR: Float, h: Float, r: Float, g: Float, b: Float) {
        val x0 = cx - baseR; val x1 = cx + baseR
        val z0 = cz - baseR; val z1 = cz + baseR
        tri(x0, by, z1, x1, by, z1, cx, by + h, cz, 0f, 0f, 1f, 0f, 0.5f, 1f, r, g, b)
        tri(x1, by, z1, x1, by, z0, cx, by + h, cz, 0f, 0f, 1f, 0f, 0.5f, 1f, r * 0.92f, g * 0.92f, b * 0.92f)
        tri(x1, by, z0, x0, by, z0, cx, by + h, cz, 0f, 0f, 1f, 0f, 0.5f, 1f, r * 0.85f, g * 0.85f, b * 0.85f)
        tri(x0, by, z0, x0, by, z1, cx, by + h, cz, 0f, 0f, 1f, 0f, 0.5f, 1f, r * 0.96f, g * 0.96f, b * 0.96f)
    }

    fun dome(cx: Float, by: Float, cz: Float, radius: Float, height: Float, segs: Int, r: Float, g: Float, b: Float) {
        val rings = 4
        for (ri in 0 until rings) {
            val a0 = (ri.toFloat() / rings) * (PI.toFloat() * 0.5f)
            val a1 = ((ri + 1).toFloat() / rings) * (PI.toFloat() * 0.5f)
            val r0 = cos(a0) * radius; val y0 = by + sin(a0) * height
            val r1 = cos(a1) * radius; val y1 = by + sin(a1) * height
            for (si in 0 until segs) {
                val t0 = (si.toFloat() / segs) * (PI.toFloat() * 2f)
                val t1 = ((si + 1).toFloat() / segs) * (PI.toFloat() * 2f)
                val x00 = cx + cos(t0) * r0; val z00 = cz + sin(t0) * r0
                val x10 = cx + cos(t1) * r0; val z10 = cz + sin(t1) * r0
                val x01 = cx + cos(t0) * r1; val z01 = cz + sin(t0) * r1
                val x11 = cx + cos(t1) * r1; val z11 = cz + sin(t1) * r1
                tri(x00, y0, z00, x10, y0, z10, x11, y1, z11, 0f, 0f, 1f, 0f, 1f, 1f, r, g, b)
                if (ri < rings - 1) {
                    tri(x00, y0, z00, x11, y1, z11, x01, y1, z01, 0f, 0f, 1f, 1f, 0f, 1f, r, g, b)
                }
            }
        }
    }

    fun upload() {
        if (vertexCount == 0) return
        if (vbo == 0) {
            val arr = IntArray(1)
            GLES30.glGenBuffers(1, arr, 0)
            vbo = arr[0]
        }
        val arr = data.toFloatArray()
        val fb = ByteBuffer.allocateDirect(arr.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        fb.put(arr).position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, arr.size * 4, fb, GLES30.GL_STATIC_DRAW)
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
        vertexCount = 0
    }
}

class WorldChunk(val index: Int, val zStart: Float, val zEnd: Float) {
    val batches = MatKind.values().associateWith { MeshBatch(it) }
    val streetLightPositions = ArrayList<FloatArray>()

    fun release() {
        batches.values.forEach { it.release() }
    }
}

class EnvironmentSystem {
    companion object {
        const val CHUNK_LENGTH = 90f
        const val ROAD_HALF_WIDTH = 7.0f
    }

    var biome = Biome.TEHRAN
        private set
    private val chunks = HashMap<Int, WorldChunk>()
    private var lastQuality: GraphicsQuality? = null

    fun clear() {
        chunks.values.forEach { it.release() }
        chunks.clear()
    }

    fun setBiome(newBiome: Biome) {
        if (biome != newBiome) {
            biome = newBiome
            clear()
        }
    }

    fun getActiveChunks(carZ: Float, quality: GraphicsQuality): Collection<WorldChunk> {
        if (lastQuality != quality) {
            clear()
            lastQuality = quality
        }
        val cur = floor(carZ / CHUNK_LENGTH).toInt()
        val minIdx = cur - quality.chunkRadiusBehind
        val maxIdx = cur + quality.chunkRadiusAhead

        val iter = chunks.entries.iterator()
        while (iter.hasNext()) {
            val e = iter.next()
            if (e.key < minIdx || e.key > maxIdx) {
                e.value.release()
                iter.remove()
            }
        }

        for (idx in minIdx..maxIdx) {
            if (!chunks.containsKey(idx)) {
                chunks[idx] = buildChunk(idx, quality.enablePropDetails)
            }
        }
        return chunks.values
    }

    fun findNearestStreetLights(carX: Float, carZ: Float, maxCount: Int = 4): List<FloatArray> {
        val list = ArrayList<FloatArray>()
        for (ch in chunks.values) {
            for (p in ch.streetLightPositions) {
                val dz = p[2] - carZ
                if (dz > -20f && dz < 85f) list.add(p)
            }
        }
        list.sortBy { (it[0] - carX) * (it[0] - carX) + (it[2] - carZ) * (it[2] - carZ) }
        return list.take(maxCount)
    }

    private fun hash(seed: Int): Float {
        var n = seed * 747796405 + 2891336453.toInt()
        n = ((n shr ((n shr 28) + 4)) xor n) * 277803737
        return ((n xor (n shr 22)) and 0x7fffffff) / 2147483647f
    }

    private fun addStreetLight(c: WorldChunk, x: Float, z: Float, side: Int) {
        val pole = c.batches[MatKind.METAL]!!
        val bulb = c.batches[MatKind.LIGHT_BULB]!!
        pole.box(x, 0f, z, 0.22f, 7.2f, 0.22f, 0.34f, 0.36f, 0.38f)
        val armX = x - side * 1.15f
        pole.box(armX, 7.05f, z, 2.3f, 0.16f, 0.18f, 0.38f, 0.40f, 0.42f)
        val bx = x - side * 2.1f
        bulb.box(bx, 6.82f, z, 0.65f, 0.22f, 0.32f, 1.0f, 0.90f, 0.68f)
        c.streetLightPositions.add(floatArrayOf(bx, 6.6f, z))
    }

    private fun addCypressTree(c: WorldChunk, x: Float, z: Float, h: Float) {
        c.batches[MatKind.TRUNK]!!.box(x, 0f, z, 0.38f, h * 0.24f, 0.38f, 0.35f, 0.24f, 0.16f)
        c.batches[MatKind.FOLIAGE]!!.pyramid(x, h * 0.18f, z, h * 0.14f, h * 0.85f, 0.11f, 0.29f, 0.14f)
    }

    private fun addBroadTree(c: WorldChunk, x: Float, z: Float, h: Float, shade: Float) {
        c.batches[MatKind.TRUNK]!!.box(x, 0f, z, 0.46f, h * 0.40f, 0.46f, 0.32f, 0.22f, 0.14f)
        c.batches[MatKind.FOLIAGE]!!.pyramid(x, h * 0.32f, z, h * 0.34f, h * 0.62f, 0.14f * shade, 0.38f * shade, 0.14f * shade)
    }

    private fun addPalmTree(c: WorldChunk, x: Float, z: Float, h: Float) {
        c.batches[MatKind.TRUNK]!!.box(x, 0f, z, 0.42f, h, 0.42f, 0.48f, 0.38f, 0.26f)
        c.batches[MatKind.FOLIAGE]!!.box(x, h - 0.1f, z, 3.6f, 0.45f, 0.9f, 0.20f, 0.42f, 0.14f)
        c.batches[MatKind.FOLIAGE]!!.box(x, h - 0.1f, z, 0.9f, 0.45f, 3.6f, 0.18f, 0.38f, 0.12f)
    }

    private fun buildChunk(idx: Int, propDetails: Boolean): WorldChunk {
        val z0 = idx * CHUNK_LENGTH
        val z1 = z0 + CHUNK_LENGTH
        val c = WorldChunk(idx, z0, z1)

        val road = c.batches[MatKind.ROAD]!!
        val ground = c.batches[MatKind.GROUND]!!
        val sw = c.batches[MatKind.SIDEWALK]!!
        val water = c.batches[MatKind.WATER]!!
        val rock = c.batches[MatKind.ROCK]!!
        val brick = c.batches[MatKind.BRICK]!!
        val turq = c.batches[MatKind.TURQUOISE]!!
        val metal = c.batches[MatKind.METAL]!!

        // Main asphalt highway
        road.quadUp(-ROAD_HALF_WIDTH, z0, ROAD_HALF_WIDTH, z1, 0f, 1f, CHUNK_LENGTH / 18f, 1f, 1f, 1f)

        // Sidewalks where applicable
        if (biome.hasSidewalks) {
            sw.box(-9.2f, -0.05f, (z0 + z1) * 0.5f, 4.4f, 0.24f, CHUNK_LENGTH, 1f, 1f, 1f)
            sw.box(9.2f, -0.05f, (z0 + z1) * 0.5f, 4.4f, 0.24f, CHUNK_LENGTH, 1f, 1f, 1f)
        }

        // Ground & optional sea water
        if (biome.hasWater) {
            ground.quadUp(-420f, z0, 12f, z1, -0.04f, 24f, 8f, 1f, 1f, 1f)
            water.quadUp(12f, z0, 480f, z1, -0.65f, 18f, 6f, 1f, 1f, 1f)
            // Coastal seawall
            sw.box(11.6f, -0.6f, (z0 + z1) * 0.5f, 0.9f, 1.45f, CHUNK_LENGTH, 0.85f, 0.83f, 0.78f)
        } else {
            ground.quadUp(-420f, z0, 420f, z1, -0.04f, 36f, 8f, 1f, 1f, 1f)
        }

        // Streetlights on urban / coastal / historic roads
        val lightStep = if (biome == Biome.TEHRAN || biome == Biome.ISFAHAN || biome == Biome.SHIRAZ || biome == Biome.COASTAL_HIGHWAY) 45f else 90f
        var lz = z0 + 18f
        while (lz < z1) {
            addStreetLight(c, -8.3f, lz, -1)
            if (biome != Biome.COASTAL_HIGHWAY) addStreetLight(c, 8.3f, lz, 1)
            lz += lightStep
        }

        // Biome-specific Iranian landmarks & architecture
        when (biome) {
            Biome.TEHRAN -> {
                for (side in intArrayOf(-1, 1)) {
                    for (k in 0 until 2) {
                        val hSeed = idx * 17 + k * 7 + (if (side < 0) 3 else 11)
                        val bh = 16f + hash(hSeed) * 34f
                        val bw = 14f + hash(hSeed + 1) * 12f
                        val bz = z0 + 22f + k * 42f
                        val bx = side * (23f + hash(hSeed + 2) * 10f)
                        val tint = 0.65f + hash(hSeed + 3) * 0.25f
                        brick.box(bx, 0f, bz, bw, bh, 22f, tint, tint * 0.97f, tint * 0.93f)
                        // Rooftop mechanical room / parapet accent
                        if (propDetails) {
                            metal.box(bx, bh, bz, bw * 0.45f, 2.2f, 6f, 0.55f, 0.58f, 0.62f)
                        }
                    }
                    // Iconic distant Persian highway gantry sign (Tehran blue)
                    if (propDetails && idx % 3 == 0 && side == 1) {
                        metal.box(-8.8f, 0f, z0 + 50f, 0.35f, 6.8f, 0.35f, 0.55f, 0.57f, 0.60f)
                        metal.box(8.8f, 0f, z0 + 50f, 0.35f, 6.8f, 0.35f, 0.55f, 0.57f, 0.60f)
                        turq.box(0f, 6.1f, z0 + 50f, 18.2f, 1.35f, 0.25f, 0.08f, 0.35f, 0.72f)
                    }
                }
                // Milad-inspired distant tower silhouette every 8 chunks
                if (idx % 8 == 3) {
                    val tx = 115f
                    val tz = z0 + 45f
                    metal.box(tx, 0f, tz, 9f, 92f, 9f, 0.78f, 0.80f, 0.84f)
                    metal.box(tx, 86f, tz, 22f, 16f, 22f, 0.82f, 0.84f, 0.88f)
                    metal.box(tx, 102f, tz, 3f, 38f, 3f, 0.70f, 0.72f, 0.76f)
                }
                // Alborz northern mountains in the distance
                for (side in intArrayOf(-1, 1)) {
                    val mz = z0 + 45f
                    val mh = 55f + hash(idx * 31 + side) * 45f
                    rock.pyramid(side * 210f, 0f, mz, 95f, mh, 0.42f, 0.44f, 0.50f)
                }
            }
            Biome.NORTHERN_IRAN -> {
                for (side in intArrayOf(-1, 1)) {
                    for (k in 0 until 5) {
                        val s = idx * 29 + k * 13 + side * 5
                        val tx = side * (11f + hash(s) * 28f)
                        val tz = z0 + 8f + k * 17f
                        addBroadTree(c, tx, tz, 8f + hash(s + 1) * 7f, 0.85f + hash(s + 2) * 0.3f)
                    }
                    // Caspian pitched-roof villa
                    if (propDetails && (idx + (if (side > 0) 1 else 0)) % 2 == 0) {
                        val vx = side * 34f
                        val vz = z0 + 45f
                        brick.box(vx, 0f, vz, 11f, 6.5f, 13f, 0.92f, 0.90f, 0.85f)
                        rock.pyramid(vx, 6.5f, vz, 8.8f, 4.5f, 0.62f, 0.25f, 0.16f)
                    }
                    rock.pyramid(side * 165f, 0f, z0 + 45f, 88f, 48f + hash(idx * 19 + side) * 30f, 0.22f, 0.36f, 0.22f)
                }
            }
            Biome.IRANIAN_FOREST -> {
                for (side in intArrayOf(-1, 1)) {
                    for (k in 0 until 8) {
                        val s = idx * 41 + k * 11 + side * 7
                        val tx = side * (9.5f + hash(s) * 24f)
                        val tz = z0 + 5f + k * 11f
                        addBroadTree(c, tx, tz, 11f + hash(s + 1) * 9f, 0.72f + hash(s + 2) * 0.35f)
                    }
                }
            }
            Biome.MOUNTAIN_ROAD -> {
                // Guardrails along cliff edge
                metal.box(-7.5f, 0.55f, (z0 + z1) * 0.5f, 0.25f, 0.35f, CHUNK_LENGTH, 0.72f, 0.74f, 0.76f)
                metal.box(7.5f, 0.55f, (z0 + z1) * 0.5f, 0.25f, 0.35f, CHUNK_LENGTH, 0.72f, 0.74f, 0.76f)
                for (side in intArrayOf(-1, 1)) {
                    for (k in 0 until 3) {
                        val s = idx * 37 + k * 9 + side * 13
                        val h = 28f + hash(s) * 52f
                        val x = side * (36f + hash(s + 1) * 32f)
                        val z = z0 + 15f + k * 28f
                        rock.pyramid(x, 0f, z, 28f + hash(s + 2) * 24f, h, 0.44f, 0.36f, 0.30f)
                    }
                }
            }
            Biome.DESERT -> {
                for (side in intArrayOf(-1, 1)) {
                    for (k in 0 until 3) {
                        val s = idx * 23 + k * 7 + side * 3
                        val h = 14f + hash(s) * 28f
                        val x = side * (62f + hash(s + 1) * 65f)
                        val z = z0 + 14f + k * 28f
                        rock.pyramid(x, 0f, z, 38f + hash(s + 2) * 28f, h, 0.68f, 0.50f, 0.34f)
                    }
                }
            }
            Biome.ISFAHAN -> {
                for (side in intArrayOf(-1, 1)) {
                    // Buff-brick historic arcade wall
                    val wx = side * 16.5f
                    brick.box(wx, 0f, (z0 + z1) * 0.5f, 4.5f, 8.5f, CHUNK_LENGTH * 0.86f, 0.96f, 0.88f, 0.76f)
                    // Turquoise Persian domes & twin minarets
                    if (idx % 2 == 0) {
                        turq.dome(side * 28f, 8.5f, z0 + 45f, 8.5f, 11.5f, 10, 0.14f, 0.72f, 0.80f)
                        brick.box(side * 28f, 0f, z0 + 45f, 18f, 8.5f, 18f, 0.94f, 0.86f, 0.72f)
                        if (propDetails) {
                            brick.box(side * 22f, 0f, z0 + 30f, 2.2f, 24f, 2.2f, 0.92f, 0.84f, 0.70f)
                            turq.dome(side * 22f, 24f, z0 + 30f, 1.3f, 2.4f, 8, 0.12f, 0.76f, 0.84f)
                        }
                    }
                    addCypressTree(c, side * 11.2f, z0 + 25f, 11f)
                    addCypressTree(c, side * 11.2f, z0 + 65f, 10f)
                }
            }
            Biome.SHIRAZ -> {
                for (side in intArrayOf(-1, 1)) {
                    brick.box(side * 15.5f, 0f, (z0 + z1) * 0.5f, 1.2f, 3.6f, CHUNK_LENGTH * 0.9f, 0.92f, 0.84f, 0.72f)
                    for (k in 0 until 4) {
                        addCypressTree(c, side * (12.5f + hash(idx * 13 + k + side) * 6f), z0 + 10f + k * 21f, 11f + hash(idx * 17 + k) * 5f)
                    }
                    if (idx % 3 == 1 && side == 1) {
                        // Limestone garden pavilion
                        brick.box(28f, 0f, z0 + 45f, 14f, 9f, 14f, 0.95f, 0.90f, 0.80f)
                        turq.dome(28f, 9f, z0 + 45f, 6.2f, 6.5f, 10, 0.16f, 0.68f, 0.72f)
                    }
                }
            }
            Biome.COASTAL_HIGHWAY -> {
                for (k in 0 until 3) {
                    val pz = z0 + 15f + k * 28f
                    addPalmTree(c, -11.5f, pz, 9f + hash(idx * 11 + k) * 3.5f)
                }
                for (k in 0 until 2) {
                    rock.pyramid(-120f, 0f, z0 + 25f + k * 40f, 65f, 36f + hash(idx * 29 + k) * 24f, 0.48f, 0.44f, 0.38f)
                }
            }
        }

        c.batches.values.forEach { it.upload() }
        return c
    }
}
