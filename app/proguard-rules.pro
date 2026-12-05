-keep class com.ziadzero.hyperedge.xposed.** { *; }
-keep class com.ziadzero.hyperedge.core.** { *; }
-keepclassmembers class * extends de.robv.android.xposed.XC_MethodHook { *; }
-keepclassmembers class * extends android.view.InputEventReceiver { *; }

-dontwarn de.robv.android.xposed.**
-dontwarn android.view.InputChannel
-dontwarn android.view.InputMonitor
-dontwarn android.view.InputEventReceiver
