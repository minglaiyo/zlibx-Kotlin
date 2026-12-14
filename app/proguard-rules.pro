# Keep Hilt generated code entry points.
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-keep class * extends dagger.hilt.android.internal.managers.ViewComponentManager$FragmentContextWrapper

# Room entities are added from stage 2 onward; keep the annotation surface stable.
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# security-crypto 带入的 Tink 引用了 errorprone 注解（编译期注解，运行时缺失无害）：
# R8 缺类检查按 missing_rules.txt 的建议忽略。
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
