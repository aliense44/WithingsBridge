package pl.local.withingsbridge

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseVersionTest {
    private fun gradleFile(): File =
        listOf(File("build.gradle.kts"), File("app/build.gradle.kts")).first { it.isFile }

    @Test
    fun releaseVersionIsTwoThreeFourWithExpectedVersionCode() {
        val text = gradleFile().readText()

        assertTrue("versionName must be 2.3.4", Regex("versionName\\s*=\\s*\"2\\.3\\.4\"").containsMatchIn(text))
        assertTrue("versionCode must be 18", Regex("versionCode\\s*=\\s*18\\b").containsMatchIn(text))
    }
}
