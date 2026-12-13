package pl.local.withingsbridge.data

import android.content.Context
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class Diagnostics(context: Context) {
    private val prefs = context.getSharedPreferences("bridge_diagnostics", Context.MODE_PRIVATE)
    private val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())

    @Synchronized
    fun add(message: String) {
        val safe = message.replace(Regex("[\\r\\n]+"), " ").take(MAX_MESSAGE_LENGTH)
        val old = prefs.getString(KEY, "").orEmpty().lineSequence().filter(String::isNotBlank).toList()
        val next = (old + "${formatter.format(Instant.now())}  $safe").takeLast(MAX_ENTRIES)
        prefs.edit().putString(KEY, next.joinToString("\n")).apply()
    }

    fun copyableText(): String = prefs.getString(KEY, "Brak wpisów diagnostycznych.").orEmpty()

    private companion object {
        const val KEY = "events"
        const val MAX_ENTRIES = 300
        const val MAX_MESSAGE_LENGTH = 900
    }
}
