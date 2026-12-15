package pl.local.withingsbridge

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseVersionTest {
    private fun gradleFile(): File =
        listOf(File("build.gradle.kts"), File("app/build.gradle.kts")).first { it.isFile }

    @Test
    fun releaseVersionIsTwoThreeTwoWithNextVersionCode() {
        val text = gradleFile().readText()

        assertTrue("versionName must be 2.3.2", Regex("versionName\\s*=\\s*\"2\\.3\\.2\"").containsMatchIn(text))
        assertTrue("versionCode must be 16", Regex("versionCode\\s*=\\s*16\\b").containsMatchIn(text))
    }
}
