# Keep exact AndroidManifest.xml components instantiated by Android OS
# Application
-keep class com.acecam.app.AceCamApp { *; }

# Activities
-keep class com.acecam.app.MainActivity { *; }
-keep class com.acecam.app.WidgetTrampolineActivity { *; }
-keep class com.acecam.app.sos.SosTrampolineActivity { *; }
-keep class com.acecam.app.sos.SosCountdownActivity { *; }

# Services
-keep class com.acecam.app.service.RecordingService { *; }
-keep class com.acecam.app.service.PowerButtonTriggerService { *; }
-keep class com.acecam.app.sos.SosDispatchService { *; }
-keep class com.acecam.app.battery.BatteryMonitorJobService { *; }
-keep class com.acecam.app.widget.AceCamTileService { *; }

# BroadcastReceivers & AppWidgetProviders
-keep class com.acecam.app.battery.BatteryAlertReceiver { *; }
-keep class com.acecam.app.widget.AceCamWidgetProvider { *; }
-keep class com.acecam.app.widget.AceCamSosWidgetProvider { *; }

# Keep enum names serialized to DataStore preferences
-keepclassmembers enum com.acecam.app.camera.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keepclassmembers enum com.acecam.app.sos.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keepclassmembers enum com.acecam.app.service.PowerButtonTriggerMode {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Keep Media3 PlayerView & ExoPlayer reflection targets
-keep class androidx.media3.ui.** { *; }
-dontwarn androidx.media3.**
