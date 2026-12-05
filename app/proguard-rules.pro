# Keep line numbers for readable local crash traces (nothing is uploaded anywhere).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
# OkHttp's optional TLS providers are not on Android.
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
