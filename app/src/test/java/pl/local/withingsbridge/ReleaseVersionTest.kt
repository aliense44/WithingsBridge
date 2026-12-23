package pl.local.withingsbridge

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseVersionTest {
    private fun gradleFile(): File =
        listOf(File("build.gradle.kts"), File("app/build.gradle.kts")).first { it.isFile }

    @Test
    fun releaseVersionIsTwoFourZeroWithExpectedVersionCode() {
        val text = gradleFile().readText()

        assertTrue("versionName must be 2.4.0", Regex("versionName\\s*=\\s*\"2\\.4\\.0\"").containsMatchIn(text))
        assertTrue("versionCode must be 20", Regex("versionCode\\s*=\\s*20\\b").containsMatchIn(text))
    }
}
