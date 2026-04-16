# ── Tink / errorprone annotations ────────────────────────────────────────────
# androidx.security:security-crypto pulls in Tink, which references errorprone
# annotations at compile time. These classes are not present at runtime so R8
# must be told to ignore them.
-dontwarn com.google.errorprone.annotations.**

# ── Moshi ─────────────────────────────────────────────────────────────────────
-keepclassmembers class * {
    @com.squareup.moshi.FromJson <methods>;
    @com.squareup.moshi.ToJson <methods>;
}

# ── Retrofit ─────────────────────────────────────────────────────────────────
-keepattributes Signature
-keepattributes Exceptions
-keep class retrofit2.** { *; }
-keepclasseswithmembers class * {
    @retrofit2.http.* <methods>;
}

# ── OkHttp ────────────────────────────────────────────────────────────────────
-dontwarn okhttp3.**
-dontwarn okio.**

# ── Kotlin ────────────────────────────────────────────────────────────────────
-keep class kotlin.Metadata { *; }
