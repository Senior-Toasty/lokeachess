# Keep Kotlin Serialization route metadata used by Navigation Compose
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.lokeachess.core.navigation.**$$serializer { *; }
-keepclassmembers class com.lokeachess.core.navigation.** {
    *** Companion;
}
