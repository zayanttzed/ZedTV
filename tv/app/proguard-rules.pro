# Keep kotlinx.serialization serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class com.zedtv.protocol.** { kotlinx.serialization.KSerializer serializer(...); }
-keep class org.webrtc.** { *; }
