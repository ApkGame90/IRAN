package ir.irandrive

import org.junit.Assert.*
import org.junit.Test

class VehicleCatalogTest {
    @Test fun catalogContainsExactExpectedCounts() {
        assertEquals(30, VehicleCatalog.iranianVehicles().size)
        assertEquals(21, VehicleCatalog.internationalVehicles().size)
        assertEquals(51, VehicleCatalog.allVehicles.size)
    }

    @Test fun allIdsUniqueAndDimensionsValid() {
        val ids = VehicleCatalog.allVehicles.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        for (v in VehicleCatalog.allVehicles) {
            assertTrue("${v.id} length invalid", v.lengthM in 3.5f..6.0f)
            assertTrue("${v.id} width invalid", v.widthM in 1.5f..2.2f)
            assertTrue("${v.id} height invalid", v.heightM in 1.0f..2.2f)
            assertTrue("${v.id} wheelbase invalid", v.wheelbaseM in 2.2f..3.5f)
            assertTrue("${v.id} maxSpeed invalid", v.maxSpeedKmh in 130..460)
            assertEquals(AssetStatus.MISSING, v.defaultStatus)
        }
    }
}
