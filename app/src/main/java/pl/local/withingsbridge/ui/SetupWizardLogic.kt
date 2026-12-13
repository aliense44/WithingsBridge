package pl.local.withingsbridge.ui

/** Steps of the first-run wizard, in display order. The language step is always first. */
internal enum class WizardStep(val index: Int, val optional: Boolean) {
    LANGUAGE(0, false),
    WELCOME(1, false),
    KL(2, true),
    SCALE(3, true),
    PROFILES(4, true),
    HEALTH_CONNECT(5, true),
    AUTO_SYNC(6, true),
    BACKGROUND(7, true),
    DONE(8, false),
    ;

    companion object {
        fun at(index: Int): WizardStep = entries[index.coerceIn(0, entries.lastIndex)]
    }
}

/** Pure navigation rules, kept free of Android types so they can be unit-tested. */
internal object SetupWizardProgress {
    val LAST_STEP: Int = WizardStep.entries.lastIndex
    val STEP_COUNT: Int = WizardStep.entries.size
    fun next(step: Int): Int = (step + 1).coerceAtMost(LAST_STEP)
    fun previous(step: Int): Int = (step - 1).coerceAtLeast(0)

    /** The language step has its own two buttons, so the usual Next button is hidden there. */
    fun showsNextButton(step: Int): Boolean = WizardStep.at(step) != WizardStep.LANGUAGE

    fun showsBackButton(step: Int): Boolean = step > 0

    /** "Skip to summary" is offered on the middle steps; it never leaves the wizard without the summary. */
    fun showsSkipToSummary(step: Int): Boolean = step in WizardStep.WELCOME.index until WizardStep.DONE.index

    /** Where "skip to summary" goes. */
    fun summaryStep(): Int = WizardStep.DONE.index

    /** An optional step that is not yet completed offers "Skip this step" instead of "Next". */
    fun offersSkipLabel(step: Int, stepDone: Boolean): Boolean = WizardStep.at(step).optional && !stepDone
}

/**
 * Setup summary shown on the last step. Setup counts as verified only when the KL key is verified AND the
 * connection to the scale was really tested; optional steps never affect it.
 */
internal data class SetupSummary(
    val klVerified: Boolean,
    val scaleTested: Boolean,
    val autoSyncOn: Boolean,
    val batteryUnrestricted: Boolean,
) {
    val setupVerified: Boolean get() = klVerified && scaleTested

    enum class Missing { KL, SCALE }

    val missing: List<Missing>
        get() = buildList {
            if (!klVerified) add(Missing.KL)
            if (!scaleTested) add(Missing.SCALE)
        }
}

/** Manufacturer-specific hints are only shown for Samsung; nothing else depends on the manufacturer. */
internal object BackgroundGuidance {
    fun isSamsung(manufacturer: String?): Boolean = manufacturer?.trim().equals("samsung", ignoreCase = true)
}

/** The sub-screens of the KL step. Only the mode is remembered; the key text itself is never saved in UI state. */
internal enum class KlMode { OPTIONS, MANUAL, FETCHER, EXPLAIN }


/** Live progress used to choose between the primary "Skip" and "Next" action for optional wizard steps. */
internal data class WizardStepCompletion(
    val klVerified: Boolean = false,
    val scaleTested: Boolean = false,
    val profilesConfigured: Boolean = false,
    val healthConnectConfigured: Boolean = false,
    val autoSyncEnabled: Boolean = false,
    val backgroundUnrestricted: Boolean = false,
) {
    fun isComplete(step: WizardStep): Boolean = when (step) {
        WizardStep.KL -> klVerified
        WizardStep.SCALE -> scaleTested
        WizardStep.PROFILES -> profilesConfigured
        WizardStep.HEALTH_CONNECT -> healthConnectConfigured
        WizardStep.AUTO_SYNC -> autoSyncEnabled
        WizardStep.BACKGROUND -> backgroundUnrestricted
        else -> false
    }
}

/** The Health Connect step counts as configured only when at least one WRITE permission is really granted. */
internal object HealthConnectProgress {
    /** Read-only grants, unrelated permissions and mere availability of the service never count. */
    fun writeAccessGranted(granted: Set<String>, writePermissions: Set<String>): Boolean =
        writePermissions.isNotEmpty() && granted.any { it in writePermissions }
}

/** The Profiles step counts as configured once a profile exists or a WPP user id has been mapped to one. */
internal object ProfileSetupProgress {
    fun configured(activeProfileCount: Int, mappingCount: Int): Boolean = activeProfileCount > 0 || mappingCount > 0
}
