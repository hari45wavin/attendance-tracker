# Keep kotlinx.serialization runtime and all @Serializable models/serializers under R8.
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class com.hariom.attendancetracker.data.**$$serializer { *; }
-keepclassmembers class com.hariom.attendancetracker.data.** {
    *** Companion;
}
-keepclasseswithmembers class com.hariom.attendancetracker.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Room database implementation and Glance reflection-instantiated callbacks/widgets.
-keep class * extends androidx.room.RoomDatabase
-keep class com.hariom.attendancetracker.data.local.AttendanceDatabase_Impl { *; }
-keep class * implements androidx.glance.appwidget.action.ActionCallback {
    public <init>();
}
-keep class * extends androidx.glance.appwidget.GlanceAppWidget {
    public <init>();
}
-keep class * extends androidx.glance.appwidget.GlanceAppWidgetReceiver {
    public <init>();
}
