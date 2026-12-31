package ir.irandrive

import kotlin.math.*

enum class Preset(val grip: Float, val power: Float) {
    ARCADE(1.6f, 7f),
    SIMULATION(0.9f, 5f)
}

enum class SurfaceType(val gripMultiplier: Float, val rollingDrag: Float, val dustEnabled: Boolean) {
    ASPHALT(1.0f, 0.0f, false),
    WET_ASPHALT(0.76f, 0.12f, false),
    DIRT(0.68f, 1.4f, true),
    SAND(0.55f, 2.2f, true),
    GRASS(0.62f, 1.8f, true)
}

class Input {
    @Volatile var left = false
    @Volatile var right = false
    @Volatile var gas = false
    @Volatile var brake = false
    @Volatile var hand = false
}

class Car {
    @Volatile var preset = Preset.ARCADE
    @Volatile var x = -3.5f
    @Volatile var z = 0f
    @Volatile var heading = 0f
    @Volatile var speed = 0f
    @Volatile var steerAngle = 0f
    @Volatile var wheelSpin = 0f
    @Volatile var driftFactor = 0f
    @Volatile var throttleAmount = 0f
    @Volatile var brakeLightActive = false
    @Volatile var reverseActive = false
    @Volatile var headlightsOn = false
    @Volatile var bodyPitch = 0f
    @Volatile var bodyRoll = 0f
    @Volatile var surface = SurfaceType.ASPHALT
    @Volatile var offRoad = false

    // Tunable vehicle parameters (defaults preserve Phase 1 CarTest behavior)
    @Volatile var powerScale = 1.0f
    @Volatile var gripScale = 1.0f
    @Volatile var maxSpeedMps = 60f
    @Volatile var wheelbase = 2.67f
    @Volatile var wheelRadius = 0.34f
    @Volatile var roadHalfWidth = 7.0f

    private var steer = 0f
    private var prevSpeed = 0f
    private var prevYaw = 0f

    fun applyVehicleStats(powerScale: Float, gripScale: Float, maxSpeedMps: Float, wheelbase: Float, wheelRadius: Float) {
        this.powerScale = powerScale.coerceIn(0.6f, 2.5f)
        this.gripScale = gripScale.coerceIn(0.6f, 2.0f)
        this.maxSpeedMps = maxSpeedMps.coerceIn(25f, 130f)
        this.wheelbase = wheelbase.coerceIn(2.0f, 3.8f)
        this.wheelRadius = wheelRadius.coerceIn(0.25f, 0.55f)
    }

    fun reset(startX: Float = -3.5f, startZ: Float = 0f) {
        x = startX
        z = startZ
        heading = 0f
        speed = 0f
        steer = 0f
        steerAngle = 0f
        wheelSpin = 0f
        driftFactor = 0f
        throttleAmount = 0f
        brakeLightActive = false
        reverseActive = false
        bodyPitch = 0f
        bodyRoll = 0f
        prevSpeed = 0f
        prevYaw = 0f
        offRoad = abs(x) > roadHalfWidth
    }

    fun step(i: Input, dt: Float) {
        step(i, dt, 0f, SurfaceType.ASPHALT)
    }

    fun step(i: Input, dt: Float, roadWetness: Float, offRoadSurface: SurfaceType) {
        val safeDt = dt.coerceIn(0f, 0.1f)
        offRoad = abs(x) > roadHalfWidth
        surface = when {
            offRoad -> offRoadSurface
            roadWetness > 0.25f -> SurfaceType.WET_ASPHALT
            else -> SurfaceType.ASPHALT
        }

        val grip = preset.grip * gripScale * surface.gripMultiplier
        val target = (if (i.left) 0.5f else 0f) - (if (i.right) 0.5f else 0f)
        steer += (target - steer) * min(1f, safeDt * 6f)
        steerAngle = steer

        var a = 0f
        if (i.gas) a += preset.power * powerScale
        if (i.brake) a -= if (speed > 0.5f) 9f * grip else 3f * powerScale
        speed += a * safeDt

        val resist = (0.15f + 0.0012f * speed * speed + surface.rollingDrag + (if (i.hand) 6f else 0f)) * safeDt
        speed = if (abs(speed) <= resist) 0f else speed - sign(speed) * resist
        speed = speed.coerceIn(-8f, maxSpeedMps)

        var yaw = speed / wheelbase * tan(steer)
        val limit = grip * 9.81f / max(abs(speed), 1f) * if (i.hand) 1.6f else 1f
        yaw = yaw.coerceIn(-limit, limit)
        heading += yaw * safeDt
        x += sin(heading) * speed * safeDt
        z += cos(heading) * speed * safeDt

        // Visual & feedback state
        wheelSpin += (speed / wheelRadius) * safeDt
        throttleAmount = if (i.gas) 1f else 0f
        brakeLightActive = i.brake || i.hand
        reverseActive = speed < -0.25f

        val rawDrift = if ((i.hand && abs(speed) > 4f) || (abs(steer) > 0.28f && abs(speed) > 14f)) {
            ((abs(steer) * abs(speed)) / 12f + if (i.hand) 0.65f else 0f).coerceIn(0f, 1f)
        } else 0f
        driftFactor += (rawDrift - driftFactor) * min(1f, safeDt * 5f)

        val accel = if (safeDt > 1e-4f) (speed - prevSpeed) / safeDt else 0f
        val targetPitch = (-accel * 0.012f).coerceIn(-0.08f, 0.08f)
        val targetRoll = ((yaw * speed) * 0.008f).coerceIn(-0.10f, 0.10f)
        bodyPitch += (targetPitch - bodyPitch) * min(1f, safeDt * 8f)
        bodyRoll += (targetRoll - bodyRoll) * min(1f, safeDt * 8f)
        prevSpeed = speed
        prevYaw = yaw
    }

    fun speedKmh(): Int = abs(speed * 3.6f).toInt()

    fun gearLabel(): String = when {
        reverseActive -> "R"
        abs(speed) < 0.3f -> "N"
        speed < 10f -> "1"
        speed < 19f -> "2"
        speed < 30f -> "3"
        speed < 42f -> "4"
        speed < 55f -> "5"
        else -> "6"
    }
}
