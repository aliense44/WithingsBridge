package pl.local.withingsbridge.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

/** Reference-counted FLAG_SECURE holder; main-thread only. Restores the previous flag state when the last user leaves. */
private object SecureWindowCounter {
    private var users = 0
    private var hadFlagBefore = false

    fun enter(activity: Activity) {
        if (users++ == 0) hadFlagBefore = (activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
        activity.window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
    }

    fun leave(activity: Activity) {
        if (users > 0 && --users == 0 && !hadFlagBefore) activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
}

/** Blocks screenshots, screen recording and the recents thumbnail while it is part of the composition. */
@Composable
internal fun SecureWindowEffect() {
    val context = LocalContext.current
    DisposableEffect(context) {
        val activity = context.findActivity()
        if (activity != null) SecureWindowCounter.enter(activity)
        onDispose { if (activity != null) SecureWindowCounter.leave(activity) }
    }
}

/**
 * The only place a KL is typed. Guarantees:
 *  - the value is held in plain `remember` state by the caller, never in saved instance state;
 *  - password keyboard with autocorrect, suggestions and capitalization disabled;
 *  - the window is FLAG_SECURE while the field exists;
 *  - the value is cleared when the screen stops (ON_STOP) and when the field leaves the composition.
 */
@Composable
internal fun SecureKlTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    onDone: () -> Unit = {},
) {
    SecureWindowEffect()
    val latestOnChange = rememberUpdatedState(onValueChange)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) latestOnChange.value("")
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            latestOnChange.value("")
        }
    }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { onDone() }),
    )
}
