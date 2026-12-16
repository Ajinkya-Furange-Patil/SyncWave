# Keep JNI entry points invoked from native C++17 engine
-keepclasseswithmembernames,includedescriptorclasses class com.syncwave.app.audio.NativeAudioBridge {
    native <methods>;
}
-keep class com.syncwave.app.audio.NativeAudioBridge { *; }

# Keep Android OS manifest-declared components
-keep class com.syncwave.app.SyncWaveApplication { *; }
-keep class com.syncwave.app.service.SyncWaveCoreService { *; }
-keep class com.syncwave.app.audio.HeadsetStateReceiver { *; }
-keep class com.syncwave.app.data.TeamDbHelper { *; }

# Keep model classes used in JSON/bundle serialization
-keep class com.syncwave.app.model.** { *; }
-keep class com.syncwave.app.ui.widget.** { *; }

-dontwarn com.google.zxing.**

# Strip verbose debug logs in release for smaller DEX & cleaner runtime
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
}
