# Keep the libxposed API 102 entry and its hook-side dependencies.
-keep class com.uuapi.walletcanvas.XposedMain { *; }
-keep class com.uuapi.walletcanvas.libxposed.** { *; }
-keep class com.uuapi.walletcanvas.hook.** { *; }
-keep class io.github.libxposed.** { *; }
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-dontwarn io.github.libxposed.**
