# Keep kotlinx.serialization & Jsoup models intact
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.SerializationKt
-keep,includedescriptorclasses class com.msrit.attendancewidget.domain.**$$serializer { *; }
-keepclassmembers class com.msrit.attendancewidget.domain.** {
    *** Companion;
}
