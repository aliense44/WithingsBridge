package pl.local.withingsbridge.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class PrivacyRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface {
                    Column(Modifier.padding(24.dp)) {
                        Text("Prywatność danych zdrowotnych", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "Withings Bridge odczytuje pomiary lokalnie przez Bluetooth, zapisuje je na tym telefonie i może przekazać obsługiwane typy do Health Connect. Nie łączy się z chmurą Withings. Dane gościa nie są eksportowane bez ręcznego przypisania profilu. Możesz cofnąć uprawnienia w ustawieniach Health Connect.",
                            modifier = Modifier.padding(top = 12.dp),
                        )
                    }
                }
            }
        }
    }
}
