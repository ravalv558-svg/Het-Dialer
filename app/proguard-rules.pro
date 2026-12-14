# HET Dialer Release R8 / ProGuard Configuration
# Applied only to release builds (isMinifyEnabled = true, isShrinkResources = true).

# Preserve line numbers for readable crash diagnostics while hiding original file paths.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# ---------------------------------------------------------------------------
# 1. AndroidManifest Components & Android Telecom Entry Points
# ---------------------------------------------------------------------------
-keep class com.example.MainActivity { *; }
-keep class com.example.telecom.InCallActivity { *; }
-keep class com.example.telecom.ColorInCallService { *; }
-keep class com.example.telecom.CallActionReceiver { *; }
-keep class androidx.core.content.FileProvider { *; }

# ---------------------------------------------------------------------------
# 2. Jetpack ViewModel Reflective Constructor
# ---------------------------------------------------------------------------
-keepclassmembers class com.example.viewmodel.DialerViewModel {
    public <init>(android.app.Application);
}

# ---------------------------------------------------------------------------
# 3. Persisted Enums (SharedPreferences & JSON serialized by .name / valueOf)
#    Prevent R8 enum unboxing/renaming so stored preferences and themes survive
#    app upgrades and release obfuscation cleanly.
# ---------------------------------------------------------------------------
-keep enum com.example.model.AppThemeMode {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}
-keep enum com.example.model.ContactSortOrder {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}
-keep enum com.example.model.OutgoingSimPreferenceMode {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}
-keep enum com.example.model.AppBackgroundStyle {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}
-keep enum com.example.model.ButtonShapeStyle {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}
-keep enum com.example.model.DialpadButtonVisualStyle {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}
-keep enum com.example.model.DialpadCallButtonStyle {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}
-keep enum com.example.model.ButtonSizeScale {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}
-keep enum com.example.model.ContactHeaderStyle {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}
-keep enum com.example.model.CallHistoryLayoutStyle {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}
-keep enum com.example.model.CallDirectionIconStyle {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}
-keep enum com.example.model.IncomingCallLayoutStyle {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}
-keep enum com.example.model.OutgoingCallLayoutStyle {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}
-keep enum com.example.model.OngoingButtonVisualStyle {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}
-keep enum com.example.model.WaveformAccentStyle {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}
-keep enum com.example.model.StudioFontFamily {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}
-keep enum com.example.model.AnimationMotionStyle {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}
-keep enum com.example.data.CallWallpaperType {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}

# ---------------------------------------------------------------------------
# 4. App Icon & Call Recording Persisted Option Enums
# ---------------------------------------------------------------------------
-keep enum com.example.data.AppIconOption {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}
-keep enum com.example.telecom.CallRecordingQuality {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}
-keep enum com.example.telecom.CallRecordingStorageLocation {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}
-keep enum com.example.telecom.CallRecordingAudioFormat {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}
-keep enum com.example.telecom.AutoRecordingRule {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}
-keep enum com.example.telecom.AutoCleanupPolicy {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}
-keep enum com.example.model.CallDirection {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}
-keep enum com.example.ui.components.DialerBottomTab {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}

