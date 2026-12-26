# Keep app components instantiated by Android OS
-keep class com.acecam.app.widget.** { *; }
-keep class com.acecam.app.service.** { *; }
-keep class com.acecam.app.sos.** { *; }
-keep class com.acecam.app.battery.** { *; }
-keep class com.acecam.app.AceCamApp { *; }
-keep class com.acecam.app.WidgetTrampolineActivity { *; }
-keep class com.acecam.app.MainActivity { *; }

# Keep enum names serialized to DataStore preferences
-keepclassmembers enum com.acecam.app.camera.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keepclassmembers enum com.acecam.app.sos.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Keep Media3 PlayerView & ExoPlayer reflection targets
-keep class androidx.media3.ui.** { *; }
-dontwarn androidx.media3.**
