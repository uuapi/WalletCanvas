package com.uuapi.walletcanvas.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Loads a value on the IO dispatcher and re-runs when [key] changes.
 * Root shell reads (`su` + `cat`) are slow and must never run during composition.
 */
@Composable
internal fun <T> rememberLoaded(key: Any?, loader: () -> T): State<T?> =
    produceState<T?>(initialValue = null, key) {
        value = withContext(Dispatchers.IO) { loader() }
    }
