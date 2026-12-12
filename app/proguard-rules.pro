-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# kotlinx.serialization
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.yansheng.clash.**$$serializer { *; }
-keepclassmembers class com.yansheng.clash.** { *** Companion; }
-keepclasseswithmembers class com.yansheng.clash.** { kotlinx.serialization.KSerializer serializer(...); }
-keep class com.yansheng.clash.data.** { *; }
-keep class com.yansheng.clash.service.ConfigImportServer$* { *; }

# NanoHTTPD & OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
-dontwarn fi.iki.elonen.**
-keep class fi.iki.elonen.** { *; }

# Wear OS Tiles & Ongoing
-keep class com.yansheng.clash.tile.** { *; }
-keep class com.yansheng.clash.service.** { *; }
