package com.uuapi.walletcanvas;

import com.uuapi.walletcanvas.core.root.RootShell;
import com.uuapi.walletcanvas.hook.WalletArtHook;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

/** libxposed API 102 entry: no-arg constructor + onPackageReady. */
public class XposedMain extends XposedModule {
    public XposedMain() {
    }

    /** API 101 compatibility constructor (framework reflects on two-arg form). */
    public XposedMain(XposedInterface base, XposedModuleInterface.ModuleLoadedParam param) {
        attachApi101(base);
    }

    private void attachApi101(XposedInterface base) {
        try {
            getClass().getMethod("attachFramework", XposedInterface.class, Runnable.class)
                    .invoke(this, base, (Runnable) () -> { });
        } catch (Throwable ignored) {
            try {
                getClass().getMethod("attachFramework", XposedInterface.class).invoke(this, base);
            } catch (Throwable e) {
                android.util.Log.e("WalletCanvas", "cannot attach framework api classes", e);
            }
        }
    }

    @Override
    public void onPackageReady(XposedModuleInterface.PackageReadyParam param) {
        if (!RootShell.WALLET_PACKAGE.equals(param.getPackageName())) return;
        try {
            WalletArtHook.INSTANCE.install(this, param.getClassLoader(), getFrameworkName() + " " + getFrameworkVersion());
        } catch (Throwable e) {
            android.util.Log.e("WalletCanvas", "hook install failed", e);
        }
    }
}
