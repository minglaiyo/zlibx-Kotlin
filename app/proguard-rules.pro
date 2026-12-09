# Keep Hilt generated code entry points.
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-keep class * extends dagger.hilt.android.internal.managers.ViewComponentManager$FragmentContextWrapper

# Room entities are added from stage 2 onward; keep the annotation surface stable.
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
