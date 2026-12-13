package pl.local.withingsbridge

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.appcompat.app.AppCompatActivity
import pl.local.withingsbridge.ui.BridgeApp

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        AppLanguage.restoreIfNeeded(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            // The app is always dark. `auto` followed the phone's light theme and made
            // status/navigation icons dark over the transparent navy app background.
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        setContent { BridgeApp() }
    }
}
