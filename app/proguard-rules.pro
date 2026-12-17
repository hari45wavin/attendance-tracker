# Keep kotlinx.serialization runtime and generated backup DTO serializers intact under R8.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class com.hariom.attendancetracker.data.backup.**$$serializer { *; }
-keepclassmembers class com.hariom.attendancetracker.data.backup.** {
    *** Companion;
}
-keepclasseswithmembers class com.hariom.attendancetracker.data.backup.** {
    kotlinx.serialization.KSerializer serializer(...);
}
