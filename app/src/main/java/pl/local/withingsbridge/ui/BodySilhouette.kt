package pl.local.withingsbridge.ui

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import pl.local.withingsbridge.R
import pl.local.withingsbridge.data.BiologicalSex
import pl.local.withingsbridge.data.LocalProfile

/** The supplied whole-body illustration that can be shown for an explicitly stored profile sex. */
internal enum class BodySilhouetteAsset { MALE, FEMALE }

/**
 * Resolves the illustration only from the selected profile's explicit biological-sex field. It never falls back to a
 * name, a previous profile, an Unassigned bucket or any measurement-derived value.
 */
internal object BodySilhouetteSelectionLogic {
    fun forProfile(profile: LocalProfile?): BodySilhouetteAsset? = when (BiologicalSex.fromStorage(profile?.biologicalSex)) {
        BiologicalSex.MALE -> BodySilhouetteAsset.MALE
        BiologicalSex.FEMALE -> BodySilhouetteAsset.FEMALE
        null -> null
    }

    fun forSelection(selection: ProfileSelection, profiles: List<LocalProfile>): BodySilhouetteAsset? {
        val named = selection as? ProfileSelection.Named ?: return null
        val profile = profiles.firstOrNull { it.name.equals(named.name, ignoreCase = true) } ?: return null
        return forProfile(profile)
    }
}

/** Draws a cyan variant of the supplied figure; the silhouette shape is unchanged and carries no regional data. */
@Composable
internal fun BodySilhouette(asset: BodySilhouetteAsset, modifier: Modifier = Modifier) {
    val drawable = when (asset) {
        BodySilhouetteAsset.MALE -> R.drawable.body_silhouette_male_cyan
        BodySilhouetteAsset.FEMALE -> R.drawable.body_silhouette_female_cyan
    }
    Image(
        painter = painterResource(drawable),
        contentDescription = stringResource(R.string.body_silhouette_cd),
        contentScale = ContentScale.Fit,
        modifier = modifier,
    )
}
