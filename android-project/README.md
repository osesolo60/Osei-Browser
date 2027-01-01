# Osei Browser (Android)

**Package name:** `com.Osei.browser`  
**Platform:** Android (minSdk 24, targetSdk 35, compileSdk 35)  
**Stack:** Kotlin, Jetpack Compose, Material 3, Android WebView (`androidx.webkit`), Room Database, DataStore Preferences, Kotlin Coroutines & StateFlow, Navigation Compose.

> **Package casing note:** This project uses the exact package name `com.Osei.browser` as requested. Google Play Console and Android Lint generally recommend all-lowercase package names (for example `com.osei.browser`). If you decide to rename before your first Play Store upload, refactor `namespace`, `applicationId`, and the Kotlin package path consistently across `app/build.gradle.kts` and `src/`.

## Architecture

```
app/src/main/java/com/Osei/browser/
├── OseiBrowserApplication.kt
├── MainActivity.kt
├── data/
│   ├── AppContainer.kt
│   └── BrowserPreferences.kt
├── database/
│   ├── Entities.kt
│   ├── Daos.kt
│   └── OseiDatabase.kt
├── domain/
│   └── Models.kt
├── repository/
│   └── BrowserRepository.kt
├── security/
│   ├── UrlValidator.kt
│   └── SecurityManager.kt
├── browser/
│   ├── BrowserTabManager.kt
│   ├── OseiWebViewFactory.kt
│   └── BrowserViewModel.kt
├── downloads/
│   └── OseiDownloadManager.kt
├── navigation/
│   └── BrowserNavGraph.kt
├── components/
│   ├── OseiLogo.kt
│   ├── AddressBar.kt
│   └── BottomToolbar.kt
├── settings/
│   └── SettingsScreen.kt
└── ui/
    ├── theme/Theme.kt
    ├── HomeScreen.kt
    ├── BrowserScreen.kt
    ├── TabsScreen.kt
    ├── BookmarksScreen.kt
    ├── HistoryScreen.kt
    └── DownloadsScreen.kt
```

## Security Guarantees

- **Strict SSL handling:** `onReceivedSslError` always calls `handler.cancel()`. Invalid certificates are never bypassed.
- **Scheme & URL validation:** Only `http` and `https` schemes load in WebView. `javascript:`, `file:`, `content:`, `data:`, and `vbscript:` are rejected.
- **No JavaScript bridge:** `addJavascriptInterface` is never attached to untrusted web content.
- **Hardened WebView:** `allowFileAccess = false`, `allowContentAccess = false`, `allowFileAccessFromFileURLs = false`, `allowUniversalAccessFromFileURLs = false`, `mixedContentMode = MIXED_CONTENT_NEVER_ALLOW`, `safeBrowsingEnabled = true`.
- **Safe downloads:** High-risk executable extensions trigger explicit warnings and filenames are sanitized before passing to Android `DownloadManager`.
- **Incognito isolation:** Private tabs do not write to Room history or bookmarks and trigger session/cookie/cache clearing when the last private tab closes. Private browsing only removes local records and does not conceal network traffic from websites, networks, or ISPs.

## Build Instructions (Requires Android Studio / JDK 17 / Android SDK 35)

```bash
# 1. Generate Gradle wrapper if opening via CLI (Android Studio handles this automatically)
gradle wrapper --gradle-version 8.11.1

# 2. Run unit tests (URL validation, security, tabs, downloads, navigation)
./gradlew testDebugUnitTest

# 3. Run instrumented Room database tests (requires emulator or connected device)
./gradlew connectedDebugAndroidTest

# 4. Build debug APK
./gradlew assembleDebug
# Output: app/build/outputs/apk/debug/app-debug.apk

# 5. Build signed release App Bundle (.aab) for Google Play
export OSEI_KEYSTORE_PATH="/path/to/osei-upload.jks"
export OSEI_KEYSTORE_PASSWORD="your-store-password"
export OSEI_KEY_ALIAS="upload"
export OSEI_KEY_PASSWORD="your-key-password"
./gradlew bundleRelease
# Output: app/build/outputs/bundle/release/app-release.aab
```

## Google Play Store Checklist

1. Create an upload keystore with `keytool` and back it up securely outside source control.
2. Enrol in **Play App Signing** in Google Play Console.
3. Verify `minSdk = 24` and `targetSdk = 35` comply with current Play target API requirements.
4. Provide a publicly hosted Privacy Policy detailing local-only storage, optional site permissions (camera, mic, location), and WebView behavior.
5. Complete the **Data Safety** form accurately.
6. Upload screenshots for phones and 7-inch / 10-inch tablets, feature graphic (1024x500), and launcher icon (512x512 PNG).
7. Run **Internal Testing** track first to test WebView downloads, file uploads, SSL blocking, and dark/light theming on physical devices.
8. Keep `android:usesCleartextTraffic="false"` and verify ProGuard/R8 release shrink rules in release builds.

## Build Verification Status

This source tree was authored inside a Node.js web workspace without Java, Gradle, or the Android SDK. **No APK compilation or Gradle test execution has been run here.** Run the Gradle commands above locally in Android Studio or CI to compile, verify all tests pass, and produce the signed APK/AAB.
