package com.retainwise.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import com.retainwise.Retainwise

/**
 * Tells retainwise which screen is showing, once each time it enters the composition (or its name changes):
 *
 * ```
 * @Composable
 * fun SettingsScreen() {
 *     RetainwiseScreen("Settings")
 *     ...
 * }
 * ```
 *
 * The same as calling `Retainwise.screen("Settings")` yourself. Screen names are matched by your surveys'
 * "In your mobile app" screen rules.
 */
@Composable
fun RetainwiseScreen(name: String) {
    DisposableEffect(name) {
        Retainwise.screen(name)
        onDispose { }
    }
}
