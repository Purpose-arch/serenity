# Serenity VPN R8 rules
-keepattributes *Annotation*
-keepattributes Signature

# Preserve kotlinx.serialization metadata
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}
-keep,includedescriptorclasses class com.serenity.vpn.core.model.**$$serializer { *; }
-keepclassmembers class com.serenity.vpn.core.model.** {
    *** Companion;
}

# Preserve gomobile / libbox JNI bindings
-keep class io.nekohasekai.libbox.** { *; }
-keep class go.** { *; }
-dontwarn io.nekohasekai.libbox.**
-dontwarn go.**
