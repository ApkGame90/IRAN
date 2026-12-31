package ir.irandrive

import org.junit.Assert.*
import org.junit.Test

class GraphicsConfigTest {
    @Test fun profilesDifferInPipelineFeatures() {
        assertFalse(GraphicsQuality.LOW.enableShadows)
        assertTrue(GraphicsQuality.MEDIUM.enableShadows)
        assertTrue(GraphicsQuality.HIGH.enableShadows)
        assertTrue(GraphicsQuality.HIGH.shadowMapSize > GraphicsQuality.MEDIUM.shadowMapSize)
        assertTrue(GraphicsQuality.HIGH.maxParticles > GraphicsQuality.MEDIUM.maxParticles)
        assertTrue(GraphicsQuality.MEDIUM.maxParticles > GraphicsQuality.LOW.maxParticles)
        assertTrue(GraphicsQuality.HIGH.drawDistance > GraphicsQuality.LOW.drawDistance)
        assertFalse(GraphicsQuality.LOW.enableNormalMap)
        assertTrue(GraphicsQuality.HIGH.enableNormalMap)
        assertFalse(GraphicsQuality.LOW.enableToneMapping)
        assertTrue(GraphicsQuality.HIGH.enableToneMapping)
    }

    @Test fun profileCyclingWrapsCleanly() {
        assertEquals(GraphicsQuality.MEDIUM, GraphicsQuality.LOW.next())
        assertEquals(GraphicsQuality.HIGH, GraphicsQuality.MEDIUM.next())
        assertEquals(GraphicsQuality.LOW, GraphicsQuality.HIGH.next())
    }
}
