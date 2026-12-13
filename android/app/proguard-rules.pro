# Preserve flutter_rust_bridge and JNI native callbacks in release builds
-keep class * extends com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.** { *; }
-keep class net.java.dev.jna.** { *; }
-keep class io.flutter.embedding.** { *; }
-keep class com.lokeachess.app.** { *; }
