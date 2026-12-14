package pl.local.withingsbridge.ble

import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Test

class AutoBleLastSyncChangesTest {
    @Test
    fun emitsPersistedTimestampAndWorkerUpdates() = runBlocking {
        val prefs = FakeSharedPreferences()
        prefs.putLong(AUTO_BLE_LAST_SYNC_KEY, 100L)

        val values = mutableListOf<Long?>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            observeLastSyncChanges(prefs).take(2).toList(values)
        }
        yield()
        prefs.putLong(AUTO_BLE_LAST_SYNC_KEY, 200L)
        job.join()

        assertEquals(listOf(100L, 200L), values)
    }

    @Test
    fun ignoresUnrelatedPreferenceChanges() = runBlocking {
        val prefs = FakeSharedPreferences()
        prefs.putLong(AUTO_BLE_LAST_SYNC_KEY, 100L)

        val values = mutableListOf<Long?>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            observeLastSyncChanges(prefs).take(2).toList(values)
        }
        yield()
        prefs.putString("unrelated", "ignored")
        prefs.putLong(AUTO_BLE_LAST_SYNC_KEY, 300L)
        job.join()

        assertEquals(listOf(100L, 300L), values)
    }

    private class FakeSharedPreferences : SharedPreferences {
        private val values = mutableMapOf<String, Any?>()
        private val listeners = mutableSetOf<SharedPreferences.OnSharedPreferenceChangeListener>()

        fun putLong(key: String, value: Long) {
            values[key] = value
            notifyChanged(key)
        }

        fun putString(key: String, value: String?) {
            values[key] = value
            notifyChanged(key)
        }

        private fun notifyChanged(key: String) {
            listeners.toList().forEach { it.onSharedPreferenceChanged(this, key) }
        }

        override fun getAll(): MutableMap<String, *> = values.toMutableMap()
        override fun getString(key: String, defValue: String?): String? = values[key] as? String ?: defValue
        override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? =
            @Suppress("UNCHECKED_CAST") (values[key] as? MutableSet<String>) ?: defValues
        override fun getInt(key: String, defValue: Int): Int = values[key] as? Int ?: defValue
        override fun getLong(key: String, defValue: Long): Long = values[key] as? Long ?: defValue
        override fun getFloat(key: String, defValue: Float): Float = values[key] as? Float ?: defValue
        override fun getBoolean(key: String, defValue: Boolean): Boolean = values[key] as? Boolean ?: defValue
        override fun contains(key: String): Boolean = values.containsKey(key)
        override fun edit(): SharedPreferences.Editor = FakeEditor()
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
            listeners += listener
        }
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
            listeners -= listener
        }

        private inner class FakeEditor : SharedPreferences.Editor {
            private val changes = mutableMapOf<String, Any?>()
            private val removals = mutableSetOf<String>()

            override fun putString(key: String, value: String?): SharedPreferences.Editor = apply { changes[key] = value }
            override fun putStringSet(key: String, values: MutableSet<String>?): SharedPreferences.Editor = apply { changes[key] = values }
            override fun putInt(key: String, value: Int): SharedPreferences.Editor = apply { changes[key] = value }
            override fun putLong(key: String, value: Long): SharedPreferences.Editor = apply { changes[key] = value }
            override fun putFloat(key: String, value: Float): SharedPreferences.Editor = apply { changes[key] = value }
            override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor = apply { changes[key] = value }
            override fun remove(key: String): SharedPreferences.Editor = apply { removals += key }
            override fun clear(): SharedPreferences.Editor = apply { removals += changes.keys + values.keys }
            override fun commit(): Boolean { apply(); return true }
            override fun apply() {
                removals.forEach { values.remove(it) }
                changes.forEach { (key, value) -> values[key] = value }
                (removals + changes.keys).forEach(::notifyChanged)
            }
        }
    }
}
