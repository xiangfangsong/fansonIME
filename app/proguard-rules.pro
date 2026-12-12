-keep class com.sun.jna.** { *; }
-keep class org.vosk.** { *; }
# JNA's desktop window handles are unavailable on Android and unused by Vosk.
-dontwarn java.awt.Component
-dontwarn java.awt.GraphicsEnvironment
-dontwarn java.awt.HeadlessException
-dontwarn java.awt.Window
