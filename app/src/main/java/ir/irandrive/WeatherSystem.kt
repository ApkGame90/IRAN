package ir.irandrive

import kotlin.math.*

enum class TimeOfDay(val displayFa: String) {
    MORNING("صبح"),
    NOON("ظهر"),
    SUNSET("غروب"),
    NIGHT("شب");

    fun next(): TimeOfDay = values()[(ordinal + 1) % values().size]
}

enum class WeatherType(val displayFa: String) {
    CLEAR("صاف"),
    CLOUDY("ابری"),
    RAIN("بارانی"),
    FOG("مه‌آلود");

    fun next(): WeatherType = values()[(ordinal + 1) % values().size]
}

data class AtmosphereState(
    val sunDirX: Float,
    val sunDirY: Float,
    val sunDirZ: Float,
    val sunColorR: Float,
    val sunColorG: Float,
    val sunColorB: Float,
    val sunIntensity: Float,
    val skyTopR: Float,
    val skyTopG: Float,
    val skyTopB: Float,
    val skyHorizonR: Float,
    val skyHorizonG: Float,
    val skyHorizonB: Float,
    val ambientSkyR: Float,
    val ambientSkyG: Float,
    val ambientSkyB: Float,
    val ambientGroundR: Float,
    val ambientGroundG: Float,
    val ambientGroundB: Float,
    val fogR: Float,
    val fogG: Float,
    val fogB: Float,
    val fogDensity: Float,
    val cloudCoverage: Float,
    val rainIntensity: Float,
    val roadWetness: Float,
    val starVisibility: Float,
    val exposure: Float,
    val streetLightsOn: Boolean,
    val autoHeadlightsOn: Boolean
)

object WeatherSystem {
    fun compute(time: TimeOfDay, weather: WeatherType, biomeFogBias: Float = 1f): AtmosphereState {
        var sunDirX: Float
        var sunDirY: Float
        var sunDirZ: Float
        var sunR: Float
        var sunG: Float
        var sunB: Float
        var sunInt: Float
        var topR: Float
        var topG: Float
        var topB: Float
        var horR: Float
        var horG: Float
        var horB: Float
        var ambSkyR: Float
        var ambSkyG: Float
        var ambSkyB: Float
        var ambGndR: Float
        var ambGndG: Float
        var ambGndB: Float
        var stars = 0f
        var exposure = 1.05f
        var streetLights = false
        var autoHead = false

        when (time) {
            TimeOfDay.MORNING -> {
                sunDirX = 0.72f; sunDirY = 0.42f; sunDirZ = 0.55f
                sunR = 1.00f; sunG = 0.88f; sunB = 0.72f; sunInt = 2.0f
                topR = 0.24f; topG = 0.48f; topB = 0.82f
                horR = 0.86f; horG = 0.80f; horB = 0.74f
                ambSkyR = 0.42f; ambSkyG = 0.48f; ambSkyB = 0.58f
                ambGndR = 0.24f; ambGndG = 0.22f; ambGndB = 0.18f
                exposure = 1.02f
            }
            TimeOfDay.NOON -> {
                sunDirX = 0.28f; sunDirY = 0.88f; sunDirZ = 0.38f
                sunR = 1.00f; sunG = 0.98f; sunB = 0.93f; sunInt = 2.6f
                topR = 0.17f; topG = 0.44f; topB = 0.86f
                horR = 0.68f; horG = 0.80f; horB = 0.94f
                ambSkyR = 0.46f; ambSkyG = 0.54f; ambSkyB = 0.68f
                ambGndR = 0.28f; ambGndG = 0.25f; ambGndB = 0.20f
                exposure = 0.98f
            }
            TimeOfDay.SUNSET -> {
                // Low golden-hour sun casting long warm shadows across the road
                sunDirX = -0.86f; sunDirY = 0.14f; sunDirZ = 0.49f
                sunR = 1.00f; sunG = 0.54f; sunB = 0.22f; sunInt = 2.45f
                topR = 0.16f; topG = 0.20f; topB = 0.42f
                horR = 0.96f; horG = 0.52f; horB = 0.26f
                ambSkyR = 0.44f; ambSkyG = 0.29f; ambSkyB = 0.27f
                ambGndR = 0.21f; ambGndG = 0.14f; ambGndB = 0.10f
                exposure = 1.10f
                streetLights = true
                autoHead = true
            }
            TimeOfDay.NIGHT -> {
                sunDirX = -0.35f; sunDirY = 0.62f; sunDirZ = -0.70f
                sunR = 0.52f; sunG = 0.64f; sunB = 0.88f; sunInt = 0.48f
                topR = 0.02f; topG = 0.04f; topB = 0.10f
                horR = 0.06f; horG = 0.09f; horB = 0.17f
                ambSkyR = 0.08f; ambSkyG = 0.11f; ambSkyB = 0.18f
                ambGndR = 0.04f; ambGndG = 0.04f; ambGndB = 0.05f
                stars = 1.0f
                exposure = 1.25f
                streetLights = true
                autoHead = true
            }
        }

        // Normalize sun direction
        val len = sqrt(sunDirX * sunDirX + sunDirY * sunDirY + sunDirZ * sunDirZ).coerceAtLeast(1e-4f)
        sunDirX /= len; sunDirY /= len; sunDirZ /= len

        var cloud = 0.18f
        var rain = 0f
        var wetness = 0f
        var fogDensity = 0.0014f * biomeFogBias

        when (weather) {
            WeatherType.CLEAR -> {
                cloud = 0.16f
                rain = 0f
                wetness = 0f
                fogDensity *= 1.0f
            }
            WeatherType.CLOUDY -> {
                cloud = 0.72f
                sunInt *= 0.62f
                topR = lerp(topR, 0.42f, 0.45f)
                topG = lerp(topG, 0.45f, 0.45f)
                topB = lerp(topB, 0.50f, 0.45f)
                horR = lerp(horR, 0.58f, 0.42f)
                horG = lerp(horG, 0.61f, 0.42f)
                horB = lerp(horB, 0.66f, 0.42f)
                stars *= 0.15f
                fogDensity *= 1.35f
            }
            WeatherType.RAIN -> {
                cloud = 0.90f
                rain = 1.0f
                wetness = 0.92f
                sunInt *= 0.42f
                topR = lerp(topR, 0.24f, 0.60f)
                topG = lerp(topG, 0.28f, 0.60f)
                topB = lerp(topB, 0.34f, 0.60f)
                horR = lerp(horR, 0.44f, 0.55f)
                horG = lerp(horG, 0.49f, 0.55f)
                horB = lerp(horB, 0.56f, 0.55f)
                ambSkyR *= 0.78f; ambSkyG *= 0.80f; ambSkyB *= 0.86f
                stars = 0f
                fogDensity *= 2.15f
                autoHead = true
            }
            WeatherType.FOG -> {
                cloud = 0.65f
                rain = 0f
                wetness = 0.28f
                sunInt *= 0.52f
                horR = lerp(horR, 0.72f, 0.55f)
                horG = lerp(horG, 0.74f, 0.55f)
                horB = lerp(horB, 0.76f, 0.55f)
                topR = lerp(topR, horR, 0.40f)
                topG = lerp(topG, horG, 0.40f)
                topB = lerp(topB, horB, 0.40f)
                stars = 0f
                fogDensity *= 4.2f
                autoHead = true
            }
        }

        // Keep night fog dark so it never turns into glowing daytime grey
        if (time == TimeOfDay.NIGHT) {
            horR *= 0.42f; horG *= 0.46f; horB *= 0.55f
            topR *= 0.45f; topG *= 0.48f; topB *= 0.56f
        }

        return AtmosphereState(
            sunDirX, sunDirY, sunDirZ,
            sunR, sunG, sunB, sunInt,
            topR, topG, topB,
            horR, horG, horB,
            ambSkyR, ambSkyG, ambSkyB,
            ambGndR, ambGndG, ambGndB,
            horR, horG, horB,
            fogDensity, cloud, rain, wetness, stars, exposure,
            streetLights, autoHead
        )
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
