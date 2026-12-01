-keep class com.lambdapioneer.argon2kt.** { *; }
-keep class com.bxb.core.crypto.** { *; }
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}
