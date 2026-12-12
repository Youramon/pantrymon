-keepattributes *Annotation*
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <methods>;
}
-dontwarn okhttp3.**
-dontwarn okio.**
