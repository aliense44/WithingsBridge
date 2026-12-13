package pl.local.withingsbridge.ble

import android.content.Context
import android.util.Log
import pl.local.withingsbridge.data.Diagnostics
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Correlated background-sync trace written to both the in-app journal and Logcat. */
internal object BackgroundBleTrace {
    private const val TAG = "WithingsBridgeBLE"

    fun log(context: Context, correlationId: String, stage: String, details: String) {
        val safeId = correlationId.takeIf { it.matches(CORRELATION_ID) } ?: "brak-id"
        val safeStage = stage.filter { it.isLetterOrDigit() || it == '_' }.take(48)
        val safeDetails = pl.local.withingsbridge.data.DiagnosticsRedactor.sanitizeLine(details, 700)
        val event = "$safeStage attempt=$safeId $safeDetails"
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT).format(Date())
        AutoBleStateStore(context).recordBackgroundEvent("$timestamp $event")
        Diagnostics(context).add(event)
        Log.i(TAG, "$timestamp $event")
    }

    private val CORRELATION_ID = Regex("[a-fA-F0-9-]{36}")
}
