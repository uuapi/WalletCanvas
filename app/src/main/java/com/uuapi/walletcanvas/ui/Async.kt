package com.uuapi.walletcanvas.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Loads a value on the IO dispatcher and re-runs when [key] changes.
 * Root shell reads (`su` + `cat`) are slow and must never run during composition.
 *
 * The previously loaded value is kept until the new one arrives, so a refresh does not flash
 * the "loading" placeholder for a frame or two.
 */
@Composable
internal fun <T> rememberLoaded(key: Any?, loader: () -> T): State<T?> {
    val state = remember { mutableStateOf<T?>(null) }
    LaunchedEffect(key) {
        val loaded = withContext(Dispatchers.IO) { loader() }
        state.value = loaded
    }
    return state
}
