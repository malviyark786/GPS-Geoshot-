# GPS GeoShot R8 / ProGuard Optimization Rules

# Keep Firestore data models and constructors intact for reflective serialization
-keep class com.example.firebase.CloudGeoPhoto { *; }
-keep class com.example.firebase.CloudStampSettings { *; }
-keep class com.example.firebase.CloudUserProfile { *; }

# Keep Room entities & database classes
-keep class com.example.data.GpsPhotoEntity { *; }

# Keep Google Mobile Ads & UMP entry points
-keep class com.google.android.gms.ads.** { *; }
-keep class com.google.android.ump.** { *; }

# Preserve readable stack trace line numbers in release crash reports
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
