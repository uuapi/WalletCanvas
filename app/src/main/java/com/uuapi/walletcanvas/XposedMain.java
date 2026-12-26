package com.uuapi.walletcanvas;

import android.annotation.SuppressLint;

import com.uuapi.walletcanvas.core.root.RootShell;
import com.uuapi.walletcanvas.hook.WalletArtHook;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

/** libxposed API 102 entry: no-arg constructor + onPackageReady. */
public class XposedMain extends XposedModule {
    /** LSPosed can deliver onPackageReady more than once per process (e.g. Wallet + GMS). */
    private static final java.util.concurrent.atomic.AtomicBoolean INSTALLED =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    public XposedMain() {
        android.util.Log.i("WalletCanvas", "module constructed (api 102)");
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
        String process = currentProcessName();
        android.util.Log.i("WalletCanvas", "onPackageReady pkg=" + param.getPackageName()
                + " process=" + process + " pid=" + android.os.Process.myPid()
                + " uid=" + android.os.Process.myUid());
        // LSPosed may report a shared/associated package (e.g. GMS) for this process, so decide
        // by the real process name first and fall back to the reported package name.
        boolean target = RootShell.WALLET_PACKAGE.equals(process)
                || RootShell.WALLET_PACKAGE.equals(param.getPackageName())
                || process.startsWith(RootShell.WALLET_PACKAGE + ":");
        if (!target) return;
        if (!INSTALLED.compareAndSet(false, true)) return;
        try {
            WalletArtHook.INSTANCE.install(this, param.getClassLoader(), getFrameworkName() + " " + getFrameworkVersion());
            android.util.Log.i("WalletCanvas", "hook install requested");
        } catch (Throwable e) {
            android.util.Log.e("WalletCanvas", "hook install failed", e);
        }
    }

    /** ActivityThread is hidden API; reading the process name is best effort and falls back to "". */
    @SuppressLint("PrivateApi")
    private static String currentProcessName() {
        try {
            Object name = Class.forName("android.app.ActivityThread")
                    .getMethod("currentProcessName")
                    .invoke(null);
            if (name instanceof String && !((String) name).isEmpty()) return (String) name;
        } catch (Throwable ignored) {
        }
        return "";
    }
}
