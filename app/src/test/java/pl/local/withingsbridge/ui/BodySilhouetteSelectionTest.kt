package pl.local.withingsbridge.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.local.withingsbridge.data.LocalProfile

class BodySilhouetteSelectionTest {
    private val male = LocalProfile(name = "Mati", biologicalSex = "male")
    private val female = LocalProfile(name = "Ania", biologicalSex = "female")

    @Test
    fun explicitMaleSexSelectsMaleAsset() {
        assertEquals(BodySilhouetteAsset.MALE, BodySilhouetteSelectionLogic.forProfile(male))
    }

    @Test
    fun explicitFemaleSexSelectsFemaleAsset() {
        assertEquals(BodySilhouetteAsset.FEMALE, BodySilhouetteSelectionLogic.forProfile(female))
    }

    @Test
    fun missingUnknownOrUnassignedSexNeverSelectsAnAsset() {
        assertNull(BodySilhouetteSelectionLogic.forProfile(null))
        assertNull(BodySilhouetteSelectionLogic.forProfile(LocalProfile(name = "No sex")))
        assertNull(BodySilhouetteSelectionLogic.forProfile(LocalProfile(name = "Unknown", biologicalSex = "other")))
        assertNull(BodySilhouetteSelectionLogic.forSelection(ProfileSelection.Unassigned, listOf(male, female)))
    }

    @Test
    fun sexIsTakenOnlyFromTheSelectedProfileNotFromItsName() {
        val misleadingName = LocalProfile(name = "Ania", biologicalSex = "male")
        assertEquals(
            BodySilhouetteAsset.MALE,
            BodySilhouetteSelectionLogic.forSelection(ProfileSelection.Named("Ania"), listOf(misleadingName)),
        )
    }

    @Test
    fun switchingProfilesSwitchesTheAssetImmediately() {
        val profiles = listOf(male, female)
        assertEquals(
            BodySilhouetteAsset.MALE,
            BodySilhouetteSelectionLogic.forSelection(ProfileSelection.Named("Mati"), profiles),
        )
        assertEquals(
            BodySilhouetteAsset.FEMALE,
            BodySilhouetteSelectionLogic.forSelection(ProfileSelection.Named("Ania"), profiles),
        )
    }
}
