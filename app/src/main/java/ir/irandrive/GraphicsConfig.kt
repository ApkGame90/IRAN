package ir.irandrive

enum class GraphicsQuality(
    val displayFa: String,
    val enableShadows: Boolean,
    val shadowMapSize: Int,
    val pcfSamples: Int,
    val enableNormalMap: Boolean,
    val enablePbrLighting: Boolean,
    val enableReflections: Boolean,
    val enableToneMapping: Boolean,
    val enableFog: Boolean,
    val enableParticles: Boolean,
    val maxParticles: Int,
    val enableTireMarks: Boolean,
    val maxTireMarks: Int,
    val enableHeadlightBeams: Boolean,
    val enableStreetLights: Boolean,
    val enablePropDetails: Boolean,
    val drawDistance: Float,
    val lodNearDistance: Float,
    val lodMidDistance: Float,
    val chunkRadiusAhead: Int,
    val chunkRadiusBehind: Int,
    val targetFps: Int,
    val anisotropy: Float,
    val textureSize: Int,
    val renderScale: Float
) {
    LOW(
        displayFa = "کم",
        enableShadows = false,
        shadowMapSize = 0,
        pcfSamples = 0,
        enableNormalMap = false,
        enablePbrLighting = false,
        enableReflections = false,
        enableToneMapping = false,
        enableFog = true,
        enableParticles = true,
        maxParticles = 96,
        enableTireMarks = false,
        maxTireMarks = 0,
        enableHeadlightBeams = true,
        enableStreetLights = false,
        enablePropDetails = false,
        drawDistance = 420f,
        lodNearDistance = 90f,
        lodMidDistance = 200f,
        chunkRadiusAhead = 5,
        chunkRadiusBehind = 1,
        targetFps = 30,
        anisotropy = 1f,
        textureSize = 256,
        renderScale = 0.75f
    ),
    MEDIUM(
        displayFa = "متوسط",
        enableShadows = true,
        shadowMapSize = 512,
        pcfSamples = 1,
        enableNormalMap = true,
        enablePbrLighting = true,
        enableReflections = true,
        enableToneMapping = true,
        enableFog = true,
        enableParticles = true,
        maxParticles = 280,
        enableTireMarks = true,
        maxTireMarks = 180,
        enableHeadlightBeams = true,
        enableStreetLights = true,
        enablePropDetails = true,
        drawDistance = 780f,
        lodNearDistance = 140f,
        lodMidDistance = 360f,
        chunkRadiusAhead = 8,
        chunkRadiusBehind = 2,
        targetFps = 45,
        anisotropy = 4f,
        textureSize = 512,
        renderScale = 0.90f
    ),
    HIGH(
        displayFa = "بالا",
        enableShadows = true,
        shadowMapSize = 1024,
        pcfSamples = 9,
        enableNormalMap = true,
        enablePbrLighting = true,
        enableReflections = true,
        enableToneMapping = true,
        enableFog = true,
        enableParticles = true,
        maxParticles = 640,
        enableTireMarks = true,
        maxTireMarks = 400,
        enableHeadlightBeams = true,
        enableStreetLights = true,
        enablePropDetails = true,
        drawDistance = 1250f,
        lodNearDistance = 200f,
        lodMidDistance = 540f,
        chunkRadiusAhead = 12,
        chunkRadiusBehind = 2,
        targetFps = 60,
        anisotropy = 8f,
        textureSize = 512,
        renderScale = 1.0f
    );

    fun next(): GraphicsQuality = when (this) {
        LOW -> MEDIUM
        MEDIUM -> HIGH
        HIGH -> LOW
    }
}

object GraphicsSettingsStore {
    const val PREFS_NAME = "iran_drive_prefs"
    const val KEY_QUALITY = "graphics_quality"
    const val KEY_BIOME = "selected_biome"
    const val KEY_TIME = "selected_time"
    const val KEY_WEATHER = "selected_weather"
    const val KEY_CAMERA = "camera_mode"
    const val KEY_VEHICLE = "selected_vehicle"
    const val KEY_PAINT = "vehicle_paint_index"
    const val KEY_SPOILER = "vehicle_spoiler"
    const val KEY_BODYKIT = "vehicle_bodykit"
    const val KEY_RIM = "vehicle_rim_index"
}
