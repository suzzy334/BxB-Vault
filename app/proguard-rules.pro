# Strip all debug logs in release builds so sensitive traces never remain
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int i(...);
    public static int w(...);
    public static int d(...);
    public static int e(...);
}

# Keep SQLCipher JNI entry points
-keep class net.zetetic.database.sqlcipher.** { *; }
-keep class net.zetetic.database.** { *; }

# Keep Argon2kt JNI bindings
-keep class com.lambdapioneer.argon2kt.** { *; }

# Keep Tink & Serialization models across core modules
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}
-keep class com.bxb.core.crypto.** { *; }
-keep class com.bxb.core.cards.** { *; }
-keep class com.bxb.core.vault.** { *; }
-keep class com.bxb.feature.scan.** { *; }
-keep class com.bxb.feature.nfc.** { *; }
-keep class com.bxb.blackbox.autofill.** { *; }
