# jsoup
-keep public class org.jsoup.** { public *; }
-dontwarn org.jspecify.annotations.**
-dontwarn com.google.re2j.**
# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-keepclassmembers @kotlinx.serialization.Serializable class ** { *** Companion; }
