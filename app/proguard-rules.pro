# Gym Core — R8 / ProGuard release rules

# Keep line numbers & source file names for Crashlytics/Play Console stack traces
-keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod,*Annotation*
-keep class kotlin.Metadata { *; }

# ==================== Room Database ====================
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class com.gymcore.app.data.local.** { *; }

# ==================== JSON / Models / Backup / Share ====================
-keep class com.gymcore.app.models.** { *; }
-keep class com.gymcore.app.backup.** { *; }
-keep class com.gymcore.app.share.** { *; }
-keep class com.gymcore.app.nutrition.FoodCatalogItem { *; }
-keep class com.gymcore.app.nutrition.FoodCategory { *; }
-keep class com.gymcore.app.nutrition.FoodColorProfile { *; }
-keep class com.gymcore.app.nutrition.MexicanFoodLabelsManifest** { *; }
-keep class com.gymcore.app.nutrition.GemmaTextMealParser** { *; }
-keep class com.gymcore.app.ui.workout.ActiveWorkoutDraftStore** { *; }

# ==================== Firebase Auth & Firestore ====================
-keep class com.google.firebase.** { *; }
-keepattributes Signature
-keepclassmembers class * {
    @com.google.firebase.firestore.PropertyName *;
    @com.google.firebase.firestore.Exclude *;
}

# ==================== Google Play Billing v9 ====================
-keep class com.android.billingclient.** { *; }
-keep class com.gymcore.app.billing.** { *; }

# ==================== MediaPipe, LiteRT, LiteRT-LM & TFLite ====================
-keep class com.google.mediapipe.** { *; }
-keep class com.google.ai.edge.** { *; }
-keep class org.tensorflow.** { *; }
-keep class com.google.mlkit.** { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# ==================== Charts, Lottie, Glide & Security Crypto ====================
-keep class com.github.mikephil.charting.** { *; }
-keep class com.airbnb.lottie.** { *; }
-keep class com.bumptech.glide.** { *; }
-keep class com.google.crypto.tink.** { *; }

# ==================== Safe R8 dontwarn for optional/compile-only refs ====================
-dontwarn org.tensorflow.**
-dontwarn com.google.mediapipe.**
-dontwarn com.google.ai.edge.**
-dontwarn com.google.mlkit.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn org.checkerframework.**
-dontwarn com.google.j2objc.annotations.**
-dontwarn com.google.api.client.**
-dontwarn org.joda.time.**
-dontwarn sun.misc.Unsafe
