# Room entities, DAOs, and generated implementations
-keep class com.smartspend.ai.data.** { *; }

# Keep Parcelable / Serializable / Credential classes
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}

# Anthropic Java SDK (Jackson, Kotlin module, OkHttp, Apache HTTP client)
-keep class com.anthropic.** { *; }
-dontwarn com.anthropic.**
-dontwarn com.fasterxml.jackson.**
-dontwarn org.apache.hc.**
-dontwarn org.slf4j.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.**

# PDFBox-Android (bank statement PDF import)
-keep class com.tom_roush.pdfbox.** { *; }
-dontwarn com.tom_roush.pdfbox.**
-dontwarn org.bouncycastle.**

# Google Identity / Credential Manager
-keep class com.google.android.libraries.identity.googleid.** { *; }
-keep class androidx.credentials.** { *; }
-dontwarn androidx.credentials.**
