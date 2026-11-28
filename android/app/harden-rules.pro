# Release builds with -PnxHarden=true: only the game-component package is renamed. Nothing is removed or optimised, and every other class keeps its name.
-dontshrink
-dontoptimize
-dontwarn **
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keep class !hernandez.kiwinative.kiwi.plugin.**,** { *; }
# The library finds these by name (JNI symbols), the manifest names the activity
-keep class hernandez.kiwinative.kiwi.plugin.ExtNative { *; }
-keep class hernandez.kiwinative.kiwi.plugin.ExtActivity { <init>(...); }
