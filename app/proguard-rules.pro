# The Xposed entry point and every hook class are looked up by name from
# META-INF/xposed/java_init.list and de.robv.android.xposed.XposedBridge.
-keep class io.syskil.module.SyskilInit { public <init>(...); public void *(...); }
-keep class io.syskil.module.** { public *; }
-keep class io.syskil.core.** { *; }
-keep class de.robv.android.xposed.** { *; }
-dontwarn de.robv.android.xposed.**
-keepattributes *Annotation*, Signature
