# Keep JNA runtime classes required by UniFFI Kotlin bindings
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.Structure {
    public *;
}
-dontwarn java.awt.**
-dontwarn com.sun.jna.platform.**

# Keep generated UniFFI bindings
-keep class com.lokeachess.rust.uniffi.** { *; }
