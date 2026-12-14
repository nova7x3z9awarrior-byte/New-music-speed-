# Add project specific ProGuard rules here.
-keepattributes Signature,InnerClasses,EnclosingMethod

# Media3 & Session
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# DataStore & Coroutines
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}
-dontwarn kotlinx.coroutines.**
-dontwarn org.slf4j.**

# Coil
-dontwarn coil.**
