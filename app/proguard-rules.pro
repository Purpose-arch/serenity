# Serenity VPN R8 rules
-keepattributes *Annotation*
-keepattributes Signature
-keepattributes InnerClasses
-keepattributes EnclosingMethod

# Keep kotlinx.serialization (R8 full-mode safe) for ALL packages (core.model + data.SerenitySnapshot)
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class **
-keep,includedescriptorclasses class <1>$$serializer { *; }

-keep class com.serenity.vpn.core.model.** { *; }
-keep class com.serenity.vpn.data.SerenitySnapshot { *; }
-keep class com.serenity.vpn.data.ActiveTunnelMeta { *; }
-keep,includedescriptorclasses class com.serenity.vpn.core.model.**$$serializer { *; }
-keep,includedescriptorclasses class com.serenity.vpn.data.**$$serializer { *; }
-keepclassmembers class com.serenity.vpn.core.model.** {
    *** Companion;
}
-keepclassmembers class com.serenity.vpn.data.** {
    *** Companion;
}

# Preserve gomobile / libbox JNI bindings
-keep class io.nekohasekai.libbox.** { *; }
-keep class go.** { *; }
-dontwarn io.nekohasekai.libbox.**
-dontwarn go.**
