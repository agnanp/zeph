# Zeph Minimalist Launcher ProGuard / R8 Rules
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keep,includedescriptorclasses class com.zeph.launcher.data.LauncherBackupData$$serializer { *; }
-keepclassmembers class com.zeph.launcher.data.LauncherBackupData {
    *** Companion;
}
-keepclasseswithmembers class com.zeph.launcher.data.LauncherBackupData$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
