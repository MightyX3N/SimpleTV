# Kadb and its crypto (BouncyCastle, SPAKE2) use reflection.
-keep class com.flyfishxu.kadb.** { *; }
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**
-keep class org.conscrypt.** { *; }
-dontwarn org.conscrypt.**
-dontwarn javax.naming.**
-dontwarn java.lang.management.**
-dontwarn org.xmlpull.**
# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-keep,includedescriptorclasses class io.github.mightyx3n.simpletv.**$$serializer { *; }
-keepclassmembers class io.github.mightyx3n.simpletv.** { *** Companion; }
-keepclasseswithmembers class io.github.mightyx3n.simpletv.** { kotlinx.serialization.KSerializer serializer(...); }
