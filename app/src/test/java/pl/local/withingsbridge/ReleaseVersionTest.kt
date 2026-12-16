package pl.local.withingsbridge

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseVersionTest {
    private fun gradleFile(): File =
        listOf(File("build.gradle.kts"), File("app/build.gradle.kts")).first { it.isFile }

    @Test
    fun releaseVersionIsTwoThreeThreeWithExpectedVersionCode() {
        val text = gradleFile().readText()

        assertTrue("versionName must be 2.3.3", Regex("versionName\\s*=\\s*\"2\\.3\\.3\"").containsMatchIn(text))
        assertTrue("versionCode must be 17", Regex("versionCode\\s*=\\s*17\\b").containsMatchIn(text))
    }
}
