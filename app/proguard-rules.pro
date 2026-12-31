# Minimal ProGuard / R8 rules for MyJarvisAssistant
-keepattributes *Annotation*
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class com.myjarvis.assistant.accessibility.ScreenNode { *; }
-keep class com.myjarvis.assistant.voice.DiscoveredModel { *; }
