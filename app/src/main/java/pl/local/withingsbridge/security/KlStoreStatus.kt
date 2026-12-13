package pl.local.withingsbridge.security

import android.content.Context
import androidx.annotation.StringRes
import pl.local.withingsbridge.R
import pl.local.withingsbridge.ls

enum class KlStoreStage {
    NOT_SAVED,
    INVALID_FORMAT,
    ENCRYPTION_FAILED,
    WRITE_FAILED,
    KEYSTORE_KEY_MISSING,
    KEYSTORE_KEY_UNAVAILABLE,
    DECRYPTION_FAILED,
    READ_BACK_FAILED,
    VERIFIED,
}

/** Contains only stage and exception class; never contains KL or ciphertext. */
data class KlStoreStatus(
    val stage: KlStoreStage,
    val exceptionType: String? = null,
    val readBackStage: KlStoreStage? = null,
) {
    val usable: Boolean get() = stage == KlStoreStage.VERIFIED

    /** Resource of the user-facing message; the optional detail (exception class, read-back stage) is argument 1. */
    @StringRes
    fun messageRes(): Int = when (stage) {
        KlStoreStage.NOT_SAVED -> R.string.kl_status_not_saved
        KlStoreStage.INVALID_FORMAT -> R.string.kl_status_invalid_format
        KlStoreStage.ENCRYPTION_FAILED -> R.string.kl_status_encryption_failed
        KlStoreStage.WRITE_FAILED -> R.string.kl_status_write_failed
        KlStoreStage.KEYSTORE_KEY_MISSING -> R.string.kl_status_keystore_missing
        KlStoreStage.KEYSTORE_KEY_UNAVAILABLE -> R.string.kl_status_keystore_unavailable
        KlStoreStage.DECRYPTION_FAILED -> R.string.kl_status_decryption_failed
        KlStoreStage.READ_BACK_FAILED -> R.string.kl_status_read_back_failed
        KlStoreStage.VERIFIED -> R.string.kl_status_verified
    }

    /** Technical detail appended to the message; never contains the KL or ciphertext. */
    fun messageDetail(): String = when (stage) {
        KlStoreStage.READ_BACK_FAILED -> readBackSuffix()
        else -> exceptionSuffix()
    }

    fun userMessage(context: Context): String = context.ls(messageRes(), messageDetail())

    fun diagnosticMessage(): String = buildString {
        append("KL: stage=").append(stage.name)
        readBackStage?.let { append("; read_back_stage=").append(it.name) }
        exceptionType?.let { append("; exception=").append(it) }
    }

    private fun exceptionSuffix(): String = exceptionType?.let { " (" + it + ")" }.orEmpty()

    private fun readBackSuffix(): String = buildString {
        readBackStage?.let { append(" (read-back result: ").append(it.name).append(')') }
        exceptionType?.let { append(" (").append(it).append(')') }
    }
}
