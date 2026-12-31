package ir.irandrive

import android.content.Context
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

class GameRenderer(
    private val context: Context,
    private val car: Car,
    private val input: Input
) : GLSurfaceView.Renderer {

    @Volatile var quality: GraphicsQuality = GraphicsQuality.MEDIUM
    @Volatile var timeOfDay: TimeOfDay = TimeOfDay.SUNSET
    @Volatile var weather: WeatherType = WeatherType.CLEAR
    @Volatile var requestedBiome: Biome = Biome.TEHRAN
    @Volatile var requestedVehicleId: String = VehicleCatalog.allVehicles.first().id
    @Volatile var customization: VehicleCustomization = VehicleCustomization()
    @Volatile var manualHeadlights: Boolean = false
    @Volatile var currentFps: Int = 0
    @Volatile var loadedVehicleStatus: AssetStatus = AssetStatus.MISSING

    val camera = CameraSystem()
    private val env = EnvironmentSystem()
    private val particles = ParticleSystem(640)
    private val tireMarks = TireMarksSystem(400)

    private var pbrProg = 0
    private var shadowProg = 0
    private var skyProg = 0
    private var particleProg = 0
    private var decalProg = 0
    private var motionBlurProg = 0

    // Sky cube VBO & fullscreen quad VBO
    private var skyVbo = 0
    private var quadVbo = 0

    // Shadow map FBO
    private var shadowFbo = 0
    private var shadowTex = 0
    private var builtShadowSize = 0
    private var builtTexSize = 0

    // Planar reflection FBO (mirrors car + sky across y = 0 for wet road puddles)
    private var reflFbo = 0
    private var reflTex = 0
    private var reflDepthRbo = 0
    private var builtReflW = 0
    private var builtReflH = 0
    private val reflView = FloatArray(16)
    private val reflVp = FloatArray(16)

    // Scene FBO for radial camera motion blur (player car is drawn sharp after blur)
    private var sceneFbo = 0
    private var sceneTex = 0
    private var sceneDepthRbo = 0
    private var builtSceneW = 0
    private var builtSceneH = 0
    private val quadVerts = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, -1f, 1f, 1f, -1f, 1f, 1f)

    // Loaded vehicle GLB (overrides procedural car mesh whenever a licensed .glb is bundled)
    private var loadedModel: GlbModel? = null
    private var proceduralCar: ProceduralCarMesh? = null
    private var attemptedVehicleId: String = ""
    private val wheelModel = FloatArray(16)

    private val proj = FloatArray(16)
    private val view = FloatArray(16)
    private val viewNoTrans = FloatArray(16)
    private val vp = FloatArray(16)
    private val mvp = FloatArray(16)
    private val model = FloatArray(16)
    private val normalMat = FloatArray(9)
    private val lightView = FloatArray(16)
    private val lightProj = FloatArray(16)
    private val lightSpace = FloatArray(16)
    private val lightMvp = FloatArray(16)

    private var viewportW = 1280
    private var viewportH = 720
    private var lastNs = 0L
    private var elapsedSec = 0f
    private var fpsAccum = 0f
    private var fpsFrames = 0

    private val skyVerts = floatArrayOf(
        -1f, 1f, -1f, -1f, -1f, -1f, 1f, -1f, -1f, 1f, -1f, -1f, 1f, 1f, -1f, -1f, 1f, -1f,
        -1f, -1f, 1f, -1f, -1f, -1f, -1f, 1f, -1f, -1f, 1f, -1f, -1f, 1f, 1f, -1f, -1f, 1f,
        1f, -1f, -1f, 1f, -1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, -1f, 1f, -1f, -1f,
        -1f, -1f, 1f, -1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, -1f, 1f, -1f, -1f, 1f,
        -1f, 1f, -1f, 1f, 1f, -1f, 1f, 1f, 1f, 1f, 1f, 1f, -1f, 1f, 1f, -1f, 1f, -1f,
        -1f, -1f, -1f, -1f, -1f, 1f, 1f, -1f, -1f, 1f, -1f, -1f, -1f, -1f, 1f, 1f, -1f, 1f
    )

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        pbrProg = Shaders.compileProgram(Shaders.PBR_VERT, Shaders.PBR_FRAG, "PBR")
        shadowProg = Shaders.compileProgram(Shaders.SHADOW_VERT, Shaders.SHADOW_FRAG, "Shadow")
        skyProg = Shaders.compileProgram(Shaders.SKY_VERT, Shaders.SKY_FRAG, "Sky")
        particleProg = Shaders.compileProgram(Shaders.PARTICLE_VERT, Shaders.PARTICLE_FRAG, "Particle")
        decalProg = Shaders.compileProgram(Shaders.DECAL_VERT, Shaders.DECAL_FRAG, "Decal")
        motionBlurProg = Shaders.compileProgram(Shaders.MOTION_BLUR_VERT, Shaders.MOTION_BLUR_FRAG, "MotionBlur")

        // Upload sky cube
        val skyIds = IntArray(1)
        GLES30.glGenBuffers(1, skyIds, 0)
        skyVbo = skyIds[0]
        val sb = ByteBuffer.allocateDirect(skyVerts.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        sb.put(skyVerts).position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, skyVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, skyVerts.size * 4, sb, GLES30.GL_STATIC_DRAW)

        val qIds = IntArray(1)
        GLES30.glGenBuffers(1, qIds, 0)
        quadVbo = qIds[0]
        val qb = ByteBuffer.allocateDirect(quadVerts.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        qb.put(quadVerts).position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quadVerts.size * 4, qb, GLES30.GL_STATIC_DRAW)

        ProceduralTextures.createAll(quality.textureSize, quality.anisotropy)
        builtTexSize = quality.textureSize
        rebuildShadowFboIfNeeded()
        rebuildReflectionFboIfNeeded()
        rebuildSceneFboIfNeeded()

        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        camera.reset(car)
        lastNs = 0L
        attemptedVehicleId = ""
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportW = max(1, width)
        viewportH = max(1, height)
        GLES30.glViewport(0, 0, viewportW, viewportH)
    }

    private fun rebuildShadowFboIfNeeded() {
        val target = if (quality.enableShadows) quality.shadowMapSize else 0
        if (target == builtShadowSize) return
        if (shadowFbo != 0) {
            GLES30.glDeleteFramebuffers(1, intArrayOf(shadowFbo), 0)
            shadowFbo = 0
        }
        if (shadowTex != 0) {
            GLES30.glDeleteTextures(1, intArrayOf(shadowTex), 0)
            shadowTex = 0
        }
        builtShadowSize = target
        if (target <= 0) return

        val texIds = IntArray(1)
        GLES30.glGenTextures(1, texIds, 0)
        shadowTex = texIds[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, shadowTex)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_DEPTH_COMPONENT24,
            target, target, 0, GLES30.GL_DEPTH_COMPONENT, GLES30.GL_UNSIGNED_INT, null
        )
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

        val fboIds = IntArray(1)
        GLES30.glGenFramebuffers(1, fboIds, 0)
        shadowFbo = fboIds[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, shadowFbo)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_TEXTURE_2D, shadowTex, 0)
        GLES30.glDrawBuffers(1, intArrayOf(GLES30.GL_NONE), 0)
        GLES30.glReadBuffer(GLES30.GL_NONE)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }



    private fun rebuildSceneFboIfNeeded() {
        val want = (quality != GraphicsQuality.LOW)
        val tw = if (want) max(128, viewportW) else 0
        val th = if (want) max(72, viewportH) else 0
        if (tw == builtSceneW && th == builtSceneH) return
        if (sceneFbo != 0) { GLES30.glDeleteFramebuffers(1, intArrayOf(sceneFbo), 0); sceneFbo = 0 }
        if (sceneTex != 0) { GLES30.glDeleteTextures(1, intArrayOf(sceneTex), 0); sceneTex = 0 }
        if (sceneDepthRbo != 0) { GLES30.glDeleteRenderbuffers(1, intArrayOf(sceneDepthRbo), 0); sceneDepthRbo = 0 }
        builtSceneW = tw; builtSceneH = th
        if (tw <= 0 || th <= 0) return

        val texIds = IntArray(1)
        GLES30.glGenTextures(1, texIds, 0)
        sceneTex = texIds[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, sceneTex)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, tw, th, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

        val rboIds = IntArray(1)
        GLES30.glGenRenderbuffers(1, rboIds, 0)
        sceneDepthRbo = rboIds[0]
        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, sceneDepthRbo)
        GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT16, tw, th)

        val fboIds = IntArray(1)
        GLES30.glGenFramebuffers(1, fboIds, 0)
        sceneFbo = fboIds[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, sceneFbo)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, sceneTex, 0)
        GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_RENDERBUFFER, sceneDepthRbo)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    private fun rebuildReflectionFboIfNeeded() {
        val scale = when (quality) {
            GraphicsQuality.HIGH -> 0.5f
            GraphicsQuality.MEDIUM -> 0.35f
            GraphicsQuality.LOW -> 0f
        }
        val tw = if (scale > 0f) max(128, (viewportW * scale).toInt()) else 0
        val th = if (scale > 0f) max(72, (viewportH * scale).toInt()) else 0
        if (tw == builtReflW && th == builtReflH) return
        if (reflFbo != 0) { GLES30.glDeleteFramebuffers(1, intArrayOf(reflFbo), 0); reflFbo = 0 }
        if (reflTex != 0) { GLES30.glDeleteTextures(1, intArrayOf(reflTex), 0); reflTex = 0 }
        if (reflDepthRbo != 0) { GLES30.glDeleteRenderbuffers(1, intArrayOf(reflDepthRbo), 0); reflDepthRbo = 0 }
        if (sceneFbo != 0) { GLES30.glDeleteFramebuffers(1, intArrayOf(sceneFbo), 0); sceneFbo = 0 }
        if (sceneTex != 0) { GLES30.glDeleteTextures(1, intArrayOf(sceneTex), 0); sceneTex = 0 }
        if (sceneDepthRbo != 0) { GLES30.glDeleteRenderbuffers(1, intArrayOf(sceneDepthRbo), 0); sceneDepthRbo = 0 }
        builtReflW = tw; builtReflH = th
        if (tw <= 0 || th <= 0) return

        val texIds = IntArray(1)
        GLES30.glGenTextures(1, texIds, 0)
        reflTex = texIds[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, reflTex)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, tw, th, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

        val rboIds = IntArray(1)
        GLES30.glGenRenderbuffers(1, rboIds, 0)
        reflDepthRbo = rboIds[0]
        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, reflDepthRbo)
        GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT16, tw, th)

        val fboIds = IntArray(1)
        GLES30.glGenFramebuffers(1, fboIds, 0)
        reflFbo = fboIds[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, reflFbo)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, reflTex, 0)
        GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_RENDERBUFFER, reflDepthRbo)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    private fun ensureVehicleModelLoaded() {
        val id = requestedVehicleId
        if (id == attemptedVehicleId) return
        attemptedVehicleId = id
        loadedModel?.release()
        loadedModel = null
        proceduralCar?.release()
        proceduralCar = null
        if (reflFbo != 0) { GLES30.glDeleteFramebuffers(1, intArrayOf(reflFbo), 0); reflFbo = 0 }
        if (reflTex != 0) { GLES30.glDeleteTextures(1, intArrayOf(reflTex), 0); reflTex = 0 }
        if (reflDepthRbo != 0) { GLES30.glDeleteRenderbuffers(1, intArrayOf(reflDepthRbo), 0); reflDepthRbo = 0 }
        proceduralCar?.release()
        proceduralCar = null
        val spec = VehicleCatalog.byId(id)
        car.applyVehicleStats(
            spec.powerScale,
            spec.gripScale,
            spec.maxSpeedKmh / 3.6f,
            spec.wheelbaseM,
            spec.wheelRadiusM
        )
        val model = GltfLoader.loadGlb(context, spec.id, spec.assetPath)
        loadedModel = model
        if (model != null) {
            loadedVehicleStatus = AssetStatus.READY
        } else {
            proceduralCar = ProceduralCarMesh(spec.id, spec).also { it.upload() }
            loadedVehicleStatus = AssetStatus.MISSING
        }
    }

    private fun computeNormalMatFromModel() {
        // Upper-left 3x3 (valid for uniform scale & rotation)
        normalMat[0] = model[0]; normalMat[1] = model[1]; normalMat[2] = model[2]
        normalMat[3] = model[4]; normalMat[4] = model[5]; normalMat[5] = model[6]
        normalMat[6] = model[8]; normalMat[7] = model[9]; normalMat[8] = model[10]
    }

    private fun bindMaterialTextures(tex: MaterialTextures?, useAlbedo: Boolean, useNormal: Boolean, usePbr: Boolean) {
        if (tex != null && useAlbedo) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex.albedoId)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uAlbedoTex"), 0)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uUseAlbedoTex"), 1)
        } else {
            GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uUseAlbedoTex"), 0)
        }
        if (tex != null && useNormal) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex.normalId)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uNormalTex"), 1)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uUseNormalMap"), 1)
        } else {
            GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uUseNormalMap"), 0)
        }
        if (tex != null && usePbr) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex.roughMetalId)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uRoughMetalTex"), 2)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uUsePbrTex"), 1)
        } else {
            GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uUsePbrTex"), 0)
        }
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = if (lastNs == 0L) 0.016f else min((now - lastNs) / 1e9f, 0.05f)
        lastNs = now
        elapsedSec += dt

        fpsAccum += dt
        fpsFrames++
        if (fpsAccum >= 0.5f) {
            currentFps = (fpsFrames / fpsAccum).toInt()
            fpsAccum = 0f
            fpsFrames = 0
        }

        val q = quality
        if (q.textureSize != builtTexSize) {
            ProceduralTextures.createAll(q.textureSize, q.anisotropy)
            builtTexSize = q.textureSize
        }
        rebuildShadowFboIfNeeded()
        rebuildReflectionFboIfNeeded()
        rebuildSceneFboIfNeeded()
        env.setBiome(requestedBiome)
        ensureVehicleModelLoaded()

        val atmo = WeatherSystem.compute(timeOfDay, weather, env.biome.fogBias)
        car.headlightsOn = manualHeadlights || atmo.autoHeadlightsOn
        car.step(input, dt, atmo.roadWetness, env.biome.offRoadSurface)
        camera.update(car, dt)
        particles.update(car, atmo, q, dt)
        tireMarks.update(car, q)

        val chunks = env.getActiveChunks(car.z, q)
        val aspect = viewportW.toFloat() / viewportH.toFloat()
        Matrix.perspectiveM(proj, 0, camera.fov, aspect, 0.3f, q.drawDistance)
        Matrix.setLookAtM(view, 0, camera.eyeX, camera.eyeY, camera.eyeZ, camera.lookX, camera.lookY, camera.lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0)

        // Build directional light shadow matrix centered on player
        val shadowRange = 92f
        Matrix.orthoM(lightProj, 0, -shadowRange, shadowRange, -shadowRange, shadowRange, 10f, 280f)
        val lightDist = 115f
        Matrix.setLookAtM(
            lightView, 0,
            car.x + atmo.sunDirX * lightDist, atmo.sunDirY * lightDist, car.z + atmo.sunDirZ * lightDist,
            car.x, 0f, car.z,
            0f, 1f, 0f
        )
        Matrix.multiplyMM(lightSpace, 0, lightProj, 0, lightView, 0)

        // ---------------- Pass 1: Shadow Depth Map ----------------
        if (q.enableShadows && shadowFbo != 0 && builtShadowSize > 0) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, shadowFbo)
            GLES30.glViewport(0, 0, builtShadowSize, builtShadowSize)
            GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)
            GLES30.glUseProgram(shadowProg)
            GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(shadowProg, "uLightMVP"), 1, false, lightSpace, 0)
            GLES30.glCullFace(GLES30.GL_FRONT)
            for (ch in chunks) {
                for ((kind, batch) in ch.batches) {
                    if (kind == MatKind.GROUND || kind == MatKind.ROAD || kind == MatKind.WATER) continue
                    batch.draw()
                }
            }
            val pCarShadow = proceduralCar
            if (pCarShadow != null && loadedModel == null) {
                Matrix.setIdentityM(model, 0)
                Matrix.translateM(model, 0, car.x, 0f, car.z)
                Matrix.rotateM(model, 0, Math.toDegrees(car.heading.toDouble()).toFloat(), 0f, 1f, 0f)
                Matrix.multiplyMM(lightMvp, 0, lightSpace, 0, model, 0)
                GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(shadowProg, "uLightMVP"), 1, false, lightMvp, 0)
                pCarShadow.body.draw()
                if (customization.spoilerEnabled) pCarShadow.spoiler.draw()
            }
            GLES30.glCullFace(GLES30.GL_BACK)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        }

        // ---------------- Pass 1.5: Planar Reflection Pass (y = 0 mirror) ----------------
        val doPlanarRefl = q.enableReflections && reflFbo != 0 && builtReflW > 0 && atmo.roadWetness > 0.04f
        if (doPlanarRefl) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, reflFbo)
            GLES30.glViewport(0, 0, builtReflW, builtReflH)
            GLES30.glClearColor(atmo.skyHorizonR, atmo.skyHorizonG, atmo.skyHorizonB, 1f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

            // Mirror camera across the road plane y = 0
            Matrix.setLookAtM(
                reflView, 0,
                camera.eyeX, -camera.eyeY, camera.eyeZ,
                camera.lookX, -camera.lookY, camera.lookZ,
                0f, 1f, 0f
            )
            Matrix.multiplyMM(reflVp, 0, proj, 0, reflView, 0)

            // Save main view/vp and draw sky + reflected car into reflectionTex
            val savedView = view.copyOf()
            val savedVp = vp.copyOf()
            System.arraycopy(reflView, 0, view, 0, 16)
            System.arraycopy(reflVp, 0, vp, 0, 16)

            GLES30.glUseProgram(pbrProg)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uUsePlanarRefl"), 0)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uUseShadows"), 0)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uUseReflections"), 0)
            GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uCameraPos"), camera.eyeX, -camera.eyeY, camera.eyeZ)
            GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uSunDir"), atmo.sunDirX, atmo.sunDirY, atmo.sunDirZ)
            GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uSunColor"), atmo.sunColorR, atmo.sunColorG, atmo.sunColorB)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uSunIntensity"), atmo.sunIntensity)
            GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uAmbientSky"), atmo.ambientSkyR, atmo.ambientSkyG, atmo.ambientSkyB)
            GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uAmbientGround"), atmo.ambientGroundR, atmo.ambientGroundG, atmo.ambientGroundB)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uExposure"), atmo.exposure)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uUsePbrLighting"), if (q.enablePbrLighting) 1 else 0)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uUseToneMapping"), if (q.enableToneMapping) 1 else 0)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uUseFog"), 0)

            val glbR = loadedModel
            val pCarR = proceduralCar
            if (camera.mode != CameraMode.FIRST_PERSON) {
                if (glbR != null) drawGlbVehicle(glbR, atmo)
                else if (pCarR != null) drawProceduralVehicle(pCarR, atmo)
            }
            drawSkyDome(atmo)

            System.arraycopy(savedView, 0, view, 0, 16)
            System.arraycopy(savedVp, 0, vp, 0, 16)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        }

        // ---------------- Pass 2: Main World Color Pass ----------------
        val useMotionBlur = (q != GraphicsQuality.LOW && sceneFbo != 0 && sceneTex != 0)
        if (useMotionBlur) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, sceneFbo)
        }
        GLES30.glViewport(0, 0, viewportW, viewportH)
        GLES30.glClearColor(atmo.skyHorizonR, atmo.skyHorizonG, atmo.skyHorizonB, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        // Main PBR shader setup
        GLES30.glUseProgram(pbrProg)
        Matrix.setIdentityM(model, 0)
        computeNormalMatFromModel()
        Matrix.multiplyMM(mvp, 0, vp, 0, model, 0)

        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(pbrProg, "uMVP"), 1, false, mvp, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(pbrProg, "uModel"), 1, false, model, 0)
        GLES30.glUniformMatrix3fv(GLES30.glGetUniformLocation(pbrProg, "uNormalMat"), 1, false, normalMat, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(pbrProg, "uLightSpace"), 1, false, lightSpace, 0)

        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uUsePbrLighting"), if (q.enablePbrLighting) 1 else 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uUseShadows"), if (q.enableShadows && shadowTex != 0) 1 else 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uPcfSamples"), q.pcfSamples)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uUseReflections"), if (q.enableReflections) 1 else 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uUseToneMapping"), if (q.enableToneMapping) 1 else 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uUseFog"), if (q.enableFog) 1 else 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uRoadWetness"), atmo.roadWetness)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uTime"), elapsedSec)
        val activeSpec = VehicleCatalog.byId(requestedVehicleId)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uCameraPos"), camera.eyeX, camera.eyeY, camera.eyeZ)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uCarPos"), car.x, 0f, car.z)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uCarHeading"), car.heading)
        GLES30.glUniform2f(GLES30.glGetUniformLocation(pbrProg, "uCarHalfSize"), activeSpec.widthM * 0.5f, activeSpec.lengthM * 0.5f)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uSunDir"), atmo.sunDirX, atmo.sunDirY, atmo.sunDirZ)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uSunColor"), atmo.sunColorR, atmo.sunColorG, atmo.sunColorB)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uSunIntensity"), atmo.sunIntensity)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uAmbientSky"), atmo.ambientSkyR, atmo.ambientSkyG, atmo.ambientSkyB)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uAmbientGround"), atmo.ambientGroundR, atmo.ambientGroundG, atmo.ambientGroundB)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uFogColor"), atmo.fogR, atmo.fogG, atmo.fogB)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uFogDensity"), atmo.fogDensity)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uExposure"), atmo.exposure)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uShadowTexelSize"), if (builtShadowSize > 0) 1f / builtShadowSize else 0f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uAlpha"), 1f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uClearCoat"), 0f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uClearCoatRoughness"), 0.06f)

        // Headlights
        val fx = sin(car.heading)
        val fz = cos(car.heading)
        val rx = cos(car.heading)
        val rz = -sin(car.heading)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uHeadlightsOn"), if (car.headlightsOn && q.enableHeadlightBeams) 1 else 0)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uHeadlightPosL"), car.x + fx * 1.9f - rx * 0.65f, 0.78f, car.z + fz * 1.9f - rz * 0.65f)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uHeadlightPosR"), car.x + fx * 1.9f + rx * 0.65f, 0.78f, car.z + fz * 1.9f + rz * 0.65f)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uHeadlightDir"), fx, -0.14f, fz)

        // Streetlights
        val sLights = if (q.enableStreetLights && atmo.streetLightsOn) env.findNearestStreetLights(car.x, car.z, 4) else emptyList()
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uStreetLightCount"), sLights.size)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uStreetLightColor"), 1.0f, 0.78f, 0.45f)
        for (i in sLights.indices) {
            GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uStreetLightPos[$i]"), sLights[i][0], sLights[i][1], sLights[i][2])
        }

        // Bind shadow map on unit 3
        if (shadowTex != 0) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE3)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, shadowTex)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uShadowMap"), 3)
        }
        GLES30.glUniform2f(GLES30.glGetUniformLocation(pbrProg, "uViewportSize"), viewportW.toFloat(), viewportH.toFloat())
        if (doPlanarRefl && reflTex != 0) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE4)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, reflTex)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uPlanarReflTex"), 4)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uUsePlanarRefl"), 1)
        } else {
            GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uUsePlanarRefl"), 0)
        }

        // Draw world chunks grouped by material to minimize state switches
        for (kind in MatKind.values()) {
            val isRoad = if (kind == MatKind.ROAD) 1 else 0
            val isTerrain = if (kind == MatKind.GROUND) 1 else 0
            val isRock = if (kind == MatKind.ROCK) 1 else 0
            val isWater = if (kind == MatKind.WATER) 1 else 0
            GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uIsRoad"), isRoad)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uIsTerrain"), isTerrain)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uIsRock"), isRock)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uIsWater"), isWater)

            when (kind) {
                MatKind.ROAD -> {
                    bindMaterialTextures(ProceduralTextures.asphalt, true, q.enableNormalMap, q.enablePbrLighting)
                    GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uBaseColor"), 1f, 1f, 1f)
                    GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uMetallic"), 0.02f)
                    GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uRoughness"), 0.85f)
                    GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uEmissive"), 0f, 0f, 0f)
                }
                MatKind.GROUND -> {
                    val gTex = if (env.biome == Biome.DESERT || env.biome == Biome.MOUNTAIN_ROAD || env.biome == Biome.COASTAL_HIGHWAY)
                        ProceduralTextures.desert else ProceduralTextures.grass
                    bindMaterialTextures(gTex, true, q.enableNormalMap, q.enablePbrLighting)
                    GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uBaseColor"), 1f, 1f, 1f)
                    GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uMetallic"), 0.0f)
                    GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uRoughness"), 0.94f)
                    GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uEmissive"), 0f, 0f, 0f)
                }
                MatKind.SIDEWALK -> {
                    bindMaterialTextures(ProceduralTextures.sidewalk, true, q.enableNormalMap, q.enablePbrLighting)
                    GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uBaseColor"), 1f, 1f, 1f)
                    GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uMetallic"), 0.0f)
                    GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uRoughness"), 0.82f)
                    GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uEmissive"), 0f, 0f, 0f)
                }
                MatKind.WATER -> {
                    bindMaterialTextures(ProceduralTextures.water, true, q.enableNormalMap, q.enablePbrLighting)
                    GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uBaseColor"), 1f, 1f, 1f)
                    GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uMetallic"), 0.15f)
                    GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uRoughness"), 0.10f)
                    GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uEmissive"), 0f, 0f, 0f)
                }
                MatKind.BRICK -> {
                    bindMaterialTextures(ProceduralTextures.persianBrick, true, q.enableNormalMap, q.enablePbrLighting)
                    GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uBaseColor"), 1f, 1f, 1f)
                    GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uMetallic"), 0.0f)
                    GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uRoughness"), 0.86f)
                    GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uEmissive"), 0f, 0f, 0f)
                }
                MatKind.TURQUOISE -> {
                    bindMaterialTextures(ProceduralTextures.isfahanTile, true, q.enableNormalMap, q.enablePbrLighting)
                    GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uBaseColor"), 1f, 1f, 1f)
                    GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uMetallic"), 0.12f)
                    GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uRoughness"), 0.28f)
                    GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uEmissive"), 0f, 0f, 0f)
                }
                MatKind.METAL -> {
                    bindMaterialTextures(null, false, false, false)
                    GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uBaseColor"), 1f, 1f, 1f)
                    GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uMetallic"), 0.72f)
                    GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uRoughness"), 0.34f)
                    GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uEmissive"), 0f, 0f, 0f)
                }
                MatKind.LIGHT_BULB -> {
                    bindMaterialTextures(null, false, false, false)
                    GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uBaseColor"), 1f, 1f, 1f)
                    GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uMetallic"), 0.0f)
                    GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uRoughness"), 0.2f)
                    if (atmo.streetLightsOn) {
                        GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uEmissive"), 2.4f, 1.85f, 1.0f)
                    } else {
                        GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uEmissive"), 0f, 0f, 0f)
                    }
                }
                MatKind.ROCK -> {
                    bindMaterialTextures(ProceduralTextures.rock, true, q.enableNormalMap, q.enablePbrLighting)
                    GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uBaseColor"), 1f, 1f, 1f)
                    GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uMetallic"), 0.0f)
                    GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uRoughness"), 0.88f)
                    GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uEmissive"), 0f, 0f, 0f)
                }
                MatKind.FOLIAGE, MatKind.TRUNK -> {
                    bindMaterialTextures(null, false, false, false)
                    GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uBaseColor"), 1f, 1f, 1f)
                    GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uMetallic"), 0.0f)
                    GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uRoughness"), 0.90f)
                    GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uEmissive"), 0f, 0f, 0f)
                }
            }

            for (ch in chunks) {
                // Distance LOD culling for far props
                val distZ = abs((ch.zStart + ch.zEnd) * 0.5f - car.z)
                if (distZ > q.drawDistance + 90f) continue
                if (!q.enablePropDetails && kind == MatKind.LIGHT_BULB && distZ > q.lodMidDistance) continue
                ch.batches[kind]?.draw()
            }
        }

        // Draw tire marks & particles with alpha blending (part of world blur pass)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glDepthMask(false)
        tireMarks.draw(decalProg, vp)
        particles.draw(particleProg, vp)
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)

        // Procedural Sky Dome (part of world blur pass)
        drawSkyDome(atmo)

        // ---------------- Pass 3: Camera Motion Blur Composite + Sharp Player Car ----------------
        if (useMotionBlur) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glViewport(0, 0, viewportW, viewportH)
            GLES30.glDisable(GLES30.GL_DEPTH_TEST)
            GLES30.glUseProgram(motionBlurProg)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, sceneTex)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(motionBlurProg, "uSceneTex"), 0)
            GLES30.glUniform2f(GLES30.glGetUniformLocation(motionBlurProg, "uBlurCenter"), 0.5f, 0.54f)
            val blurStrength = ((abs(car.speed) - 9f) / 48f).coerceIn(0f, 1f)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(motionBlurProg, "uBlurStrength"), blurStrength)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(motionBlurProg, "uBlurSamples"), if (q == GraphicsQuality.HIGH) 8 else 5)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(motionBlurProg, "uBloomStrength"), if (q == GraphicsQuality.HIGH) 0.62f else 0.42f)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(motionBlurProg, "uFinalToneMap"), if (q.enableToneMapping) 1 else 0)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(motionBlurProg, "uFinalExposure"), atmo.exposure * 1.12f)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 6)
            GLES30.glEnable(GLES30.GL_DEPTH_TEST)
            GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)
        }

        // Draw player vehicle sharp on top of the motion-blurred world!
        val glb = loadedModel
        val pCar = proceduralCar
        if (camera.mode != CameraMode.FIRST_PERSON) {
            if (glb != null) {
                drawGlbVehicle(glb, atmo)
            } else if (pCar != null) {
                drawProceduralVehicle(pCar, atmo)
            }
        }
    }

    private fun drawGlbVehicle(glb: GlbModel, atmo: AtmosphereState) {
        GLES30.glUseProgram(pbrProg)
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, car.x, 0f, car.z)
        Matrix.rotateM(model, 0, Math.toDegrees(car.heading.toDouble()).toFloat(), 0f, 1f, 0f)
        Matrix.rotateM(model, 0, Math.toDegrees(car.bodyPitch.toDouble()).toFloat(), 1f, 0f, 0f)
        Matrix.rotateM(model, 0, Math.toDegrees(car.bodyRoll.toDouble()).toFloat(), 0f, 0f, 1f)
        computeNormalMatFromModel()
        Matrix.multiplyMM(mvp, 0, vp, 0, model, 0)

        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(pbrProg, "uMVP"), 1, false, mvp, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(pbrProg, "uModel"), 1, false, model, 0)
        GLES30.glUniformMatrix3fv(GLES30.glGetUniformLocation(pbrProg, "uNormalMat"), 1, false, normalMat, 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uIsRoad"), 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uIsTerrain"), 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uIsRock"), 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uIsWater"), 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uUseNormalMap"), 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uUsePbrTex"), 0)

        val paint = VehicleCatalog.paintPalette[customization.paintIndex.coerceIn(0, VehicleCatalog.paintPalette.lastIndex)]
        for (p in glb.primitives) {
            val lower = p.name.lowercase()
            val isBody = lower.contains("body") || lower.contains("paint") || lower.contains("chassis")
            val isTail = lower.contains("tail") || lower.contains("brake")
            val isHead = lower.contains("headlight") || lower.contains("lamp")
            if (isBody) {
                GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uBaseColor"), paint.r, paint.g, paint.b)
                GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uMetallic"), paint.metallic)
                GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uRoughness"), paint.roughness)
                GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uClearCoat"), 1.0f)
                GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uClearCoatRoughness"), 0.055f)
            } else {
                GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uBaseColor"), p.baseColor[0], p.baseColor[1], p.baseColor[2])
                GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uMetallic"), p.metallic)
                GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uRoughness"), p.roughness)
                GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uClearCoat"), 0.0f)
                GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uClearCoatRoughness"), 0.06f)
            }
            if (isTail && (car.brakeLightActive || atmo.autoHeadlightsOn)) {
                val boost = if (car.brakeLightActive) 3.2f else 1.2f
                GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uEmissive"), boost, 0.08f, 0.04f)
            } else if (isHead && car.headlightsOn) {
                GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uEmissive"), 3.0f, 2.85f, 2.3f)
            } else {
                GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uEmissive"), p.emissive[0], p.emissive[1], p.emissive[2])
            }
            if (p.baseColorTexId != 0) {
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, p.baseColorTexId)
                GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uAlbedoTex"), 0)
                GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uUseAlbedoTex"), 1)
            } else {
                GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uUseAlbedoTex"), 0)
            }

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, p.vbo)
            val stride = 11 * 4
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
            GLES30.glEnableVertexAttribArray(1)
            GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4)
            GLES30.glEnableVertexAttribArray(2)
            GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, stride, 6 * 4)
            GLES30.glEnableVertexAttribArray(3)
            GLES30.glVertexAttribPointer(3, 3, GLES30.GL_FLOAT, false, stride, 8 * 4)
            if (p.hasIndices) {
                GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, p.ebo)
                GLES30.glDrawElements(GLES30.GL_TRIANGLES, p.indexCount, GLES30.GL_UNSIGNED_INT, 0)
            } else {
                GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, p.vertexCount)
            }
        }
    }

    private fun drawProceduralVehicle(pCar: ProceduralCarMesh, atmo: AtmosphereState) {
        GLES30.glUseProgram(pbrProg)
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, car.x, 0f, car.z)
        Matrix.rotateM(model, 0, Math.toDegrees(car.heading.toDouble()).toFloat(), 0f, 1f, 0f)
        Matrix.rotateM(model, 0, Math.toDegrees(car.bodyPitch.toDouble()).toFloat(), 1f, 0f, 0f)
        Matrix.rotateM(model, 0, Math.toDegrees(car.bodyRoll.toDouble()).toFloat(), 0f, 0f, 1f)
        computeNormalMatFromModel()
        Matrix.multiplyMM(mvp, 0, vp, 0, model, 0)

        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(pbrProg, "uMVP"), 1, false, mvp, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(pbrProg, "uModel"), 1, false, model, 0)
        GLES30.glUniformMatrix3fv(GLES30.glGetUniformLocation(pbrProg, "uNormalMat"), 1, false, normalMat, 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uIsRoad"), 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uIsTerrain"), 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uIsRock"), 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uIsWater"), 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uUseAlbedoTex"), 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uUseNormalMap"), 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(pbrProg, "uUsePbrTex"), 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uAlpha"), 1f)

        val paint = VehicleCatalog.paintPalette[customization.paintIndex.coerceIn(0, VehicleCatalog.paintPalette.lastIndex)]
        fun setMat(
            r: Float, gr: Float, b: Float,
            metal: Float, rough: Float,
            er: Float = 0f, eg: Float = 0f, eb: Float = 0f,
            clearCoat: Float = 0f, clearCoatRough: Float = 0.06f
        ) {
            GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uBaseColor"), r, gr, b)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uMetallic"), metal)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uRoughness"), rough)
            GLES30.glUniform3f(GLES30.glGetUniformLocation(pbrProg, "uEmissive"), er, eg, eb)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uClearCoat"), clearCoat)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(pbrProg, "uClearCoatRoughness"), clearCoatRough)
        }

        // Sculpted painted body with glossy automotive clear coat
        setMat(paint.r, paint.g, paint.b, paint.metallic, paint.roughness, clearCoat = 1.0f, clearCoatRough = 0.055f)
        pCar.body.draw()

        // Tinted reflective glass
        setMat(0.06f, 0.09f, 0.12f, 0.85f, 0.08f)
        pCar.glass.draw()

        // Grille, diffuser, mirrors stem & dual exhausts
        setMat(0.11f, 0.11f, 0.12f, 0.35f, 0.52f)
        pCar.trim.draw()

        // Optional aero body kit
        if (customization.bodyKitEnabled) {
            setMat(0.08f, 0.08f, 0.09f, 0.40f, 0.32f)
            pCar.bodyKit.draw()
        }

        // Optional sculpted GT rear spoiler
        if (customization.spoilerEnabled) {
            setMat(paint.r * 0.25f, paint.g * 0.25f, paint.b * 0.25f, 0.55f, 0.28f, clearCoat = 0.75f, clearCoatRough = 0.07f)
            pCar.spoiler.draw()
        }

        // Headlights (emissive glow when active)
        if (car.headlightsOn) {
            setMat(1f, 0.96f, 0.85f, 0.1f, 0.12f, 3.2f, 2.95f, 2.3f)
        } else {
            setMat(0.82f, 0.86f, 0.90f, 0.2f, 0.18f)
        }
        pCar.headlights.draw()

        // Taillights / brake lights
        if (car.brakeLightActive) {
            setMat(1.0f, 0.10f, 0.04f, 0.1f, 0.12f, 5.5f, 0.18f, 0.05f)
        } else if (atmo.autoHeadlightsOn || car.headlightsOn) {
            setMat(0.75f, 0.06f, 0.04f, 0.1f, 0.20f, 1.5f, 0.06f, 0.03f)
        } else {
            setMat(0.55f, 0.04f, 0.04f, 0.15f, 0.22f)
        }
        pCar.taillights.draw()

        // Rim finish matching garage selection
        val rimIdx = customization.rimIndex % VehicleCatalog.rimStylesFa.size
        val (rr, rg, rb, rm, rRough) = when (rimIdx) {
            1 -> floatArrayOf(0.08f, 0.08f, 0.09f, 0.78f, 0.24f) // Sport black
            2 -> floatArrayOf(0.92f, 0.93f, 0.95f, 0.98f, 0.12f) // Chrome 5-spoke
            3 -> floatArrayOf(0.68f, 0.48f, 0.24f, 0.88f, 0.24f) // Racing bronze
            else -> floatArrayOf(0.76f, 0.78f, 0.80f, 0.88f, 0.22f) // Factory silver
        }

        val spinDeg = Math.toDegrees(car.wheelSpin.toDouble()).toFloat()
        val steerDeg = Math.toDegrees(car.steerAngle.toDouble()).toFloat()
        for (wp in pCar.wheelPositions) {
            System.arraycopy(model, 0, wheelModel, 0, 16)
            Matrix.translateM(wheelModel, 0, wp[0], wp[1], wp[2])
            if (wp[3] > 0.5f) {
                Matrix.rotateM(wheelModel, 0, steerDeg, 0f, 1f, 0f)
            }
            Matrix.rotateM(wheelModel, 0, spinDeg, 1f, 0f, 0f)
            Matrix.multiplyMM(mvp, 0, vp, 0, wheelModel, 0)
            GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(pbrProg, "uMVP"), 1, false, mvp, 0)
            GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(pbrProg, "uModel"), 1, false, wheelModel, 0)
            normalMat[0] = wheelModel[0]; normalMat[1] = wheelModel[1]; normalMat[2] = wheelModel[2]
            normalMat[3] = wheelModel[4]; normalMat[4] = wheelModel[5]; normalMat[5] = wheelModel[6]
            normalMat[6] = wheelModel[8]; normalMat[7] = wheelModel[9]; normalMat[8] = wheelModel[10]
            GLES30.glUniformMatrix3fv(GLES30.glGetUniformLocation(pbrProg, "uNormalMat"), 1, false, normalMat, 0)

            // Rubber tire
            setMat(0.07f, 0.07f, 0.08f, 0.04f, 0.88f)
            pCar.tire.draw()

            // Alloy rim
            setMat(rr, rg, rb, rm, rRough)
            pCar.rim.draw()
        }
    }

    private fun drawSkyDome(atmo: AtmosphereState) {
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glUseProgram(skyProg)
        System.arraycopy(view, 0, viewNoTrans, 0, 16)
        viewNoTrans[12] = 0f; viewNoTrans[13] = 0f; viewNoTrans[14] = 0f
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(skyProg, "uViewNoTrans"), 1, false, viewNoTrans, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(skyProg, "uProj"), 1, false, proj, 0)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(skyProg, "uSkyTop"), atmo.skyTopR, atmo.skyTopG, atmo.skyTopB)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(skyProg, "uSkyHorizon"), atmo.skyHorizonR, atmo.skyHorizonG, atmo.skyHorizonB)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(skyProg, "uSunDir"), atmo.sunDirX, atmo.sunDirY, atmo.sunDirZ)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(skyProg, "uSunColor"), atmo.sunColorR, atmo.sunColorG, atmo.sunColorB)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(skyProg, "uCloudCoverage"), atmo.cloudCoverage)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(skyProg, "uStarVisibility"), atmo.starVisibility)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(skyProg, "uTime"), elapsedSec)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, skyVbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 12, 0)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 36)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glDepthFunc(GLES30.GL_LESS)
    }

    fun release() {
        env.clear()
        particles.release()
        tireMarks.release()
        loadedModel?.release()
        loadedModel = null
        ProceduralTextures.release()
    }
}
