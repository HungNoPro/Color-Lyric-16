# Keep Xposed module entry point and libxposed API / service classes
-keep class shop.terramoor.github.io.systemui.TerraMoorModule { *; }
-keep class * extends io.github.libxposed.api.XposedModule { *; }
-keep class io.github.libxposed.** { *; }
-dontwarn io.github.libxposed.**

# Keep ContentProviders & Application entry points
-keep class shop.terramoor.github.io.lyrics.LyricBridgeProvider { *; }
-keep class shop.terramoor.github.io.diagnostics.DiagnosticProvider { *; }
-keep class shop.terramoor.github.io.settings.TerraMoorApp { *; }

# Keep SystemUI / ColorOS reflected symbols untouched
-dontwarn com.android.systemui.**
-dontwarn com.oplus.**
-dontwarn com.oplusos.**
