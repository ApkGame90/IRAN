package ir.irandrive

import android.content.Context
import android.graphics.BitmapFactory
import android.opengl.GLES30
import android.opengl.GLUtils
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import kotlin.math.max
import kotlin.math.sqrt

data class GlbPrimitive(
    val vbo: Int,
    val ebo: Int,
    val vertexCount: Int,
    val indexCount: Int,
    val hasIndices: Boolean,
    val baseColor: FloatArray,
    val metallic: Float,
    val roughness: Float,
    val emissive: FloatArray,
    val baseColorTexId: Int,
    val name: String
)

data class GlbModel(
    val vehicleId: String,
    val primitives: List<GlbPrimitive>,
    val textures: List<Int>,
    val boundRadius: Float
) {
    fun release() {
        val bufs = ArrayList<Int>()
        for (p in primitives) {
            bufs.add(p.vbo)
            if (p.hasIndices && p.ebo != 0) bufs.add(p.ebo)
        }
        if (bufs.isNotEmpty()) GLES30.glDeleteBuffers(bufs.size, bufs.toIntArray(), 0)
        if (textures.isNotEmpty()) GLES30.glDeleteTextures(textures.size, textures.toIntArray(), 0)
    }
}

/**
 * Self-contained binary glTF 2.0 (.glb) loader for OpenGL ES 3.0.
 * Loads real licensed vehicle GLB files from app/src/main/assets/models/vehicles/<id>.glb.
 * Returns null honestly when the asset file is missing or unreadable (never substitutes fake cubes).
 */
object GltfLoader {
    private const val GLB_MAGIC = 0x46546C67 // "glTF"
    private const val CHUNK_JSON = 0x4E4F534A
    private const val CHUNK_BIN = 0x004E4942

    fun assetExists(context: Context, assetPath: String): Boolean {
        return try {
            context.assets.open(assetPath).use { true }
        } catch (_: Exception) {
            false
        }
    }

    fun loadGlb(context: Context, vehicleId: String, assetPath: String): GlbModel? {
        val bytes = try {
            context.assets.open(assetPath).use { it.readBytes() }
        } catch (_: Exception) {
            return null
        }
        if (bytes.size < 20) return null

        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val magic = bb.int
        val version = bb.int
        if (magic != GLB_MAGIC || version != 2) return null
        bb.int // total length

        var jsonStr: String? = null
        var binOffset = 0
        var binLength = 0

        while (bb.remaining() >= 8) {
            val chunkLen = bb.int
            val chunkType = bb.int
            if (chunkLen < 0 || chunkLen > bb.remaining()) return null
            if (chunkType == CHUNK_JSON) {
                val arr = ByteArray(chunkLen)
                bb.get(arr)
                jsonStr = String(arr, Charsets.UTF_8)
            } else if (chunkType == CHUNK_BIN) {
                binOffset = bb.position()
                binLength = chunkLen
                bb.position(bb.position() + chunkLen)
            } else {
                bb.position(bb.position() + chunkLen)
            }
        }

        val json = try { JSONObject(jsonStr ?: return null) } catch (_: Exception) { return null }
        val bufferViews = json.optJSONArray("bufferViews") ?: return null
        val accessors = json.optJSONArray("accessors") ?: return null
        val meshes = json.optJSONArray("meshes") ?: return null
        val materials = json.optJSONArray("materials")
        val texturesJson = json.optJSONArray("textures")
        val imagesJson = json.optJSONArray("images")

        // Decode embedded textures
        val loadedTexIds = ArrayList<Int>()
        val imageTexMap = HashMap<Int, Int>()
        if (imagesJson != null && binLength > 0) {
            for (i in 0 until imagesJson.length()) {
                val img = imagesJson.getJSONObject(i)
                if (!img.has("bufferView")) continue
                val bvIdx = img.getInt("bufferView")
                val bv = bufferViews.getJSONObject(bvIdx)
                val off = binOffset + bv.optInt("byteOffset", 0)
                val len = bv.getInt("byteLength")
                if (off + len > bytes.size) continue
                val bmp = BitmapFactory.decodeByteArray(bytes, off, len) ?: continue
                val texIds = IntArray(1)
                GLES30.glGenTextures(1, texIds, 0)
                val tid = texIds[0]
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tid)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT)
                GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
                GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
                bmp.recycle()
                loadedTexIds.add(tid)
                imageTexMap[i] = tid
            }
        }

        fun readFloats(accessorIdx: Int, components: Int): FloatArray? {
            val acc = accessors.getJSONObject(accessorIdx)
            if (acc.optInt("componentType") != 5126) return null // FLOAT
            val count = acc.getInt("count")
            val bv = bufferViews.getJSONObject(acc.getInt("bufferView"))
            val stride = bv.optInt("byteStride", components * 4)
            val base = binOffset + bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
            val out = FloatArray(count * components)
            val local = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until count) {
                val p = base + i * stride
                if (p + components * 4 > bytes.size) return null
                for (c in 0 until components) out[i * components + c] = local.getFloat(p + c * 4)
            }
            return out
        }

        fun readIndices(accessorIdx: Int): IntArray? {
            val acc = accessors.getJSONObject(accessorIdx)
            val compType = acc.getInt("componentType")
            val count = acc.getInt("count")
            val bv = bufferViews.getJSONObject(acc.getInt("bufferView"))
            val base = binOffset + bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
            val out = IntArray(count)
            val local = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until count) {
                out[i] = when (compType) {
                    5121 -> local.get(base + i).toInt() and 0xFF
                    5123 -> local.getShort(base + i * 2).toInt() and 0xFFFF
                    5125 -> local.getInt(base + i * 4)
                    else -> return null
                }
            }
            return out
        }

        val outPrimitives = ArrayList<GlbPrimitive>()
        var maxRadiusSq = 1.0f

        for (m in 0 until meshes.length()) {
            val mesh = meshes.getJSONObject(m)
            val meshName = mesh.optString("name", "mesh_$m")
            val prims = mesh.optJSONArray("primitives") ?: continue
            for (p in 0 until prims.length()) {
                val prim = prims.getJSONObject(p)
                val attrs = prim.optJSONObject("attributes") ?: continue
                if (!attrs.has("POSITION")) continue
                val positions = readFloats(attrs.getInt("POSITION"), 3) ?: continue
                val vCount = positions.size / 3
                val normals = if (attrs.has("NORMAL")) readFloats(attrs.getInt("NORMAL"), 3) else null
                val uvs = if (attrs.has("TEXCOORD_0")) readFloats(attrs.getInt("TEXCOORD_0"), 2) else null

                // Interleaved layout matching PBR_VERT: pos(3), normal(3), uv(2), color(3) = 11 floats
                val interleaved = FloatArray(vCount * 11)
                for (i in 0 until vCount) {
                    val px = positions[i * 3]
                    val py = positions[i * 3 + 1]
                    val pz = positions[i * 3 + 2]
                    val r2 = px * px + py * py + pz * pz
                    if (r2 > maxRadiusSq) maxRadiusSq = r2
                    val o = i * 11
                    interleaved[o] = px
                    interleaved[o + 1] = py
                    interleaved[o + 2] = pz
                    interleaved[o + 3] = normals?.get(i * 3) ?: 0f
                    interleaved[o + 4] = normals?.get(i * 3 + 1) ?: 1f
                    interleaved[o + 5] = normals?.get(i * 3 + 2) ?: 0f
                    interleaved[o + 6] = uvs?.get(i * 2) ?: 0f
                    interleaved[o + 7] = uvs?.get(i * 2 + 1) ?: 0f
                    interleaved[o + 8] = 1f
                    interleaved[o + 9] = 1f
                    interleaved[o + 10] = 1f
                }

                val vboArr = IntArray(1)
                GLES30.glGenBuffers(1, vboArr, 0)
                val vbo = vboArr[0]
                val fb: FloatBuffer = ByteBuffer.allocateDirect(interleaved.size * 4)
                    .order(ByteOrder.nativeOrder()).asFloatBuffer()
                fb.put(interleaved).position(0)
                GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
                GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, interleaved.size * 4, fb, GLES30.GL_STATIC_DRAW)

                var ebo = 0
                var idxCount = 0
                var hasIndices = false
                if (prim.has("indices")) {
                    val indices = readIndices(prim.getInt("indices"))
                    if (indices != null) {
                        val eboArr = IntArray(1)
                        GLES30.glGenBuffers(1, eboArr, 0)
                        ebo = eboArr[0]
                        val ib: IntBuffer = ByteBuffer.allocateDirect(indices.size * 4)
                            .order(ByteOrder.nativeOrder()).asIntBuffer()
                        ib.put(indices).position(0)
                        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ebo)
                        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 4, ib, GLES30.GL_STATIC_DRAW)
                        idxCount = indices.size
                        hasIndices = true
                    }
                }

                var baseColor = floatArrayOf(0.8f, 0.8f, 0.8f)
                var metallic = 0.2f
                var roughness = 0.4f
                var emissive = floatArrayOf(0f, 0f, 0f)
                var baseTexId = 0

                if (prim.has("material") && materials != null) {
                    val mat = materials.getJSONObject(prim.getInt("material"))
                    val pbr = mat.optJSONObject("pbrMetallicRoughness")
                    if (pbr != null) {
                        val bcf = pbr.optJSONArray("baseColorFactor")
                        if (bcf != null && bcf.length() >= 3) {
                            baseColor = floatArrayOf(
                                bcf.getDouble(0).toFloat(),
                                bcf.getDouble(1).toFloat(),
                                bcf.getDouble(2).toFloat()
                            )
                        }
                        metallic = pbr.optDouble("metallicFactor", 0.2).toFloat()
                        roughness = pbr.optDouble("roughnessFactor", 0.4).toFloat()
                        val bct = pbr.optJSONObject("baseColorTexture")
                        if (bct != null && texturesJson != null) {
                            val tIdx = bct.getInt("index")
                            val srcIdx = texturesJson.getJSONObject(tIdx).optInt("source", -1)
                            baseTexId = imageTexMap[srcIdx] ?: 0
                        }
                    }
                    val em = mat.optJSONArray("emissiveFactor")
                    if (em != null && em.length() >= 3) {
                        emissive = floatArrayOf(
                            em.getDouble(0).toFloat(),
                            em.getDouble(1).toFloat(),
                            em.getDouble(2).toFloat()
                        )
                    }
                }

                outPrimitives.add(
                    GlbPrimitive(
                        vbo, ebo, vCount, idxCount, hasIndices,
                        baseColor, metallic, roughness, emissive, baseTexId, meshName
                    )
                )
            }
        }

        if (outPrimitives.isEmpty()) return null
        return GlbModel(vehicleId, outPrimitives, loadedTexIds, max(2f, sqrt(maxRadiusSq)))
    }
}
