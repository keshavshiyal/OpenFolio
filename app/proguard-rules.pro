# ProGuard rules for OpenFolio

# Android & Coroutines
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-dontwarn java.lang.invoke.**
-dontwarn javax.annotation.**

# Room
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**

# SQLCipher for Android
-keep class net.zetetic.database.** { *; }
-dontwarn net.zetetic.database.**

# PDFBox Android
-keep class com.tom_roush.pdfbox.** { *; }
-dontwarn com.tom_roush.pdfbox.**

# WorkManager Workers (keep only required Worker subclasses; HiltWorker handles DI construction)
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-dontwarn androidx.work.**
