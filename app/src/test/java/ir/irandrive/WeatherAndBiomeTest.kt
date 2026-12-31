package ir.irandrive

import org.junit.Assert.*
import org.junit.Test

class WeatherAndBiomeTest {
    @Test fun nightEnablesStreetLightsAndHeadlights() {
        val atmo = WeatherSystem.compute(TimeOfDay.NIGHT, WeatherType.CLEAR)
        assertTrue(atmo.streetLightsOn)
        assertTrue(atmo.autoHeadlightsOn)
        assertTrue(atmo.starVisibility > 0.5f)
    }

    @Test fun rainMakesRoadWetAndReducesGrip() {
        val rain = WeatherSystem.compute(TimeOfDay.NOON, WeatherType.RAIN)
        assertTrue(rain.roadWetness > 0.7f)
        assertTrue(rain.rainIntensity > 0.7f)
        assertTrue(rain.autoHeadlightsOn)

        val dry = Car(); val wet = Car()
        val inp = Input(); inp.gas = true
        repeat(180) { dry.step(inp, 1f / 60f, 0f, SurfaceType.ASPHALT) }
        repeat(180) { wet.step(inp, 1f / 60f, rain.roadWetness, SurfaceType.ASPHALT) }
        assertTrue(dry.surface == SurfaceType.ASPHALT)
        assertTrue(wet.surface == SurfaceType.WET_ASPHALT)
    }

    @Test fun fogIncreasesDensityOverClear() {
        val clear = WeatherSystem.compute(TimeOfDay.MORNING, WeatherType.CLEAR)
        val fog = WeatherSystem.compute(TimeOfDay.MORNING, WeatherType.FOG)
        assertTrue(fog.fogDensity > clear.fogDensity * 3f)
    }

    @Test fun allEightIranianBiomesExist() {
        assertEquals(8, Biome.values().size)
        assertTrue(Biome.COASTAL_HIGHWAY.hasWater)
        assertTrue(Biome.TEHRAN.hasSidewalks)
        assertEquals(SurfaceType.SAND, Biome.DESERT.offRoadSurface)
    }
}
