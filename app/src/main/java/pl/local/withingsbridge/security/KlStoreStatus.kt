package pl.local.withingsbridge.security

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

    fun userMessage(): String = when (stage) {
        KlStoreStage.NOT_SAVED -> "KL nie został jeszcze zapisany. Wpisz go i naciśnij „Zapisz klucz”."
        KlStoreStage.INVALID_FORMAT -> "KL ma nieprawidłowy format. Wymagane są dokładnie 32 znaki ASCII."
        KlStoreStage.ENCRYPTION_FAILED -> "Szyfrowanie KL nie powiodło się${exceptionSuffix()}."
        KlStoreStage.WRITE_FAILED -> "Zapis szyfrowanych danych nie powiódł się${exceptionSuffix()}."
        KlStoreStage.KEYSTORE_KEY_MISSING -> "Brakuje klucza Android Keystore do odczytu zapisanych danych. Szyfrogram zachowano; wpisz KL ponownie i zapisz."
        KlStoreStage.KEYSTORE_KEY_UNAVAILABLE -> "Klucz Android Keystore jest niedostępny lub unieważniony${exceptionSuffix()}. Zapisany szyfrogram zachowano."
        KlStoreStage.DECRYPTION_FAILED -> "Odszyfrowanie zapisanych danych KL nie powiodło się${exceptionSuffix()}."
        KlStoreStage.READ_BACK_FAILED -> "Dane zapisano, ale kontrolny odczyt po zapisie nie powiódł się${readBackSuffix()}."
        KlStoreStage.VERIFIED -> "KL zapisano i prawidłowo zweryfikowano."
    }

    fun diagnosticMessage(): String = buildString {
        append("KL: etap=").append(stage.name)
        readBackStage?.let { append("; etap_odczytu_kontrolnego=").append(it.name) }
        exceptionType?.let { append("; wyjątek=").append(it) }
    }

    private fun exceptionSuffix(): String = exceptionType?.let { " (" + it + ")" }.orEmpty()

    private fun readBackSuffix(): String = buildString {
        readBackStage?.let { append(" (wynik odczytu: ").append(it.name).append(')') }
        exceptionType?.let { append(" (").append(it).append(')') }
    }
}
