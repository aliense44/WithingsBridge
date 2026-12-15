package pl.local.withingsbridge.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.local.withingsbridge.data.BiologicalSex

class ReferenceModelsTest {
    @Test
    fun gallagherAgeBandsAndSexThresholdsMatchTheReferenceTable() {
        assertEquals(GallagherAgeBand.AGE_20_39, ReferenceModels.gallagherAgeBand(20))
        assertEquals(GallagherAgeBand.AGE_20_39, ReferenceModels.gallagherAgeBand(39))
        assertEquals(GallagherAgeBand.AGE_40_59, ReferenceModels.gallagherAgeBand(40))
        assertEquals(GallagherAgeBand.AGE_60_79, ReferenceModels.gallagherAgeBand(60))
        assertEquals(GallagherAgeBand.AGE_60_79, ReferenceModels.gallagherAgeBand(79))
        assertNull(ReferenceModels.gallagherAgeBand(19))
        assertNull(ReferenceModels.gallagherAgeBand(80))

        assertEquals(GallagherThresholds(8.0, 21.0, 26.0), ReferenceModels.gallagher(BiologicalSex.MALE, 20))
        assertEquals(GallagherThresholds(13.0, 25.0, 31.0), ReferenceModels.gallagher(BiologicalSex.MALE, 79))
        assertEquals(GallagherThresholds(21.0, 33.0, 39.0), ReferenceModels.gallagher(BiologicalSex.FEMALE, 39))
        assertEquals(GallagherThresholds(25.0, 38.0, 43.0), ReferenceModels.gallagher(BiologicalSex.FEMALE, 60))
        assertNull(ReferenceModels.gallagher(null, 40))
    }

    @Test
    fun mifflinUsesSexSpecificEquationsAndNoBmiAdjustment() {
        assertEquals(1780.0, ReferenceModels.mifflinPredictedReeKcal(BiologicalSex.MALE, 80.0, 180.0, 30)!!, 1e-9)
        assertEquals(1444.0, ReferenceModels.mifflinPredictedReeKcal(BiologicalSex.FEMALE, 70.0, 180.0, 44)!!, 1e-9)
        assertNull(ReferenceModels.mifflinPredictedReeKcal(null, 70.0, 180.0, 44))
        assertNull(ReferenceModels.mifflinPredictedReeKcal(BiologicalSex.FEMALE, 70.0, 180.0, 18))
    }
}
