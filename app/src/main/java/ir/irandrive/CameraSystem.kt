package ir.irandrive

import kotlin.math.*

enum class CameraMode(val displayFa: String) {
    FIRST_PERSON("داخل"),
    HOOD("کاپوت"),
    CHASE_CLOSE("تعقیب"),
    CHASE_FAR("دور");

    fun next(): CameraMode = values()[(ordinal + 1) % values().size]
}

class CameraSystem {
    var mode = CameraMode.CHASE_CLOSE
    var eyeX = 0f; var eyeY = 1.25f; var eyeZ = 0f
    var lookX = 0f; var lookY = 1.0f; var lookZ = 10f
    var fov = 65f

    private var smoothX = -3.5f
    private var smoothZ = -6f
    private var smoothHeading = 0f

    fun reset(car: Car) {
        smoothX = car.x - sin(car.heading) * 6f
        smoothZ = car.z - cos(car.heading) * 6f
        smoothHeading = car.heading
    }

    fun update(car: Car, dt: Float) {
        val fx = sin(car.heading)
        val fz = cos(car.heading)
        val speedRatio = (abs(car.speed) / 60f).coerceIn(0f, 1f)
        fov = 65f + speedRatio * 14f

        when (mode) {
            CameraMode.FIRST_PERSON -> {
                eyeX = car.x
                eyeY = 1.28f + car.bodyPitch * 1.4f
                eyeZ = car.z
                lookX = car.x + fx * 18f
                lookY = 1.05f + car.bodyPitch * 6.0f
                lookZ = car.z + fz * 18f
            }
            CameraMode.HOOD -> {
                eyeX = car.x + fx * 1.55f
                eyeY = 0.96f + car.bodyPitch * 1.2f
                eyeZ = car.z + fz * 1.55f
                lookX = car.x + fx * 22f
                lookY = 0.85f + car.bodyPitch * 4.0f
                lookZ = car.z + fz * 22f
            }
            CameraMode.CHASE_CLOSE -> {
                val dist = 6.2f + speedRatio * 1.6f
                smoothHeading += angleDiff(smoothHeading, car.heading) * min(1f, dt * 6f)
                val sx = sin(smoothHeading)
                val sz = cos(smoothHeading)
                val targetX = car.x - sx * dist
                val targetZ = car.z - sz * dist
                smoothX += (targetX - smoothX) * min(1f, dt * 10f)
                smoothZ += (targetZ - smoothZ) * min(1f, dt * 10f)
                eyeX = smoothX
                eyeY = 2.35f + speedRatio * 0.25f
                eyeZ = smoothZ
                lookX = car.x + fx * 6f
                lookY = 1.15f
                lookZ = car.z + fz * 6f
            }
            CameraMode.CHASE_FAR -> {
                val dist = 10.5f + speedRatio * 2.5f
                smoothHeading += angleDiff(smoothHeading, car.heading) * min(1f, dt * 4.5f)
                val sx = sin(smoothHeading)
                val sz = cos(smoothHeading)
                val targetX = car.x - sx * dist
                val targetZ = car.z - sz * dist
                smoothX += (targetX - smoothX) * min(1f, dt * 8f)
                smoothZ += (targetZ - smoothZ) * min(1f, dt * 8f)
                eyeX = smoothX
                eyeY = 4.2f + speedRatio * 0.4f
                eyeZ = smoothZ
                lookX = car.x + fx * 8f
                lookY = 1.0f
                lookZ = car.z + fz * 8f
            }
        }
    }

    private fun angleDiff(from: Float, to: Float): Float {
        var d = (to - from) % (2f * PI.toFloat())
        if (d > PI.toFloat()) d -= 2f * PI.toFloat()
        if (d < -PI.toFloat()) d += 2f * PI.toFloat()
        return d
    }
}
