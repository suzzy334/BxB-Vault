-keep class net.zetetic.database.sqlcipher.** { *; }
-keep class net.zetetic.database.** { *; }
-keep class com.bxb.core.vault.** { *; }
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}
