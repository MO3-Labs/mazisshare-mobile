# Add project specific ProGuard rules here.
# By default, the flags in this file are appended to flags specified
# in /home/maziofweb3/Android/Sdk/tools/proguard/proguard-android.txt

# Libtorrent4j JNI rules
-keep class org.libtorrent4j.** { *; }
-dontwarn org.libtorrent4j.**
-keep class com.frostwire.jlibtorrent.** { *; }
-dontwarn com.frostwire.jlibtorrent.**

-keepclasseswithmembernames class * {
    native <methods>;
}
