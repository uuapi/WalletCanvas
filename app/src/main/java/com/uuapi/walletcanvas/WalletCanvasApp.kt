package com.uuapi.walletcanvas

import android.app.Application
import com.uuapi.apkuikit.ApkUiKit

class WalletCanvasApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // COUI-Kit requires a single global initialization before any Compose content.
        ApkUiKit.initialize()
    }
}
