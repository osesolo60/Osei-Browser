# Osei Browser (Android)

**Application name:** Osei Browser  
**Application ID & Namespace:** `com.osei.browser`  
**Platform:** Android (minSdk 24, targetSdk 35, compileSdk 35)  
**Stack:** Kotlin 2.1.0, Jetpack Compose (BOM 2024.12.01), Material 3, Android WebView (`androidx.webkit` 1.12.1), Room 2.6.1, DataStore Preferences 1.1.1, Kotlin Coroutines & StateFlow, Navigation Compose.

## Architecture

```
app/src/main/java/com/osei/browser/
├── OseiBrowserApplication.kt   # Process detection + API 28+ WebView data directory suffix
├── MainActivity.kt             # Standard browsing window
├── PrivateBrowserActivity.kt   # Isolated ":private" process window with FLAG_SECURE
├── data/
│   ├── AppContainer.kt
│   └── BrowserPreferences.kt   # Includes normal-only tab persistence & recovery
├── database/
│   ├── Entities.kt
│   ├── Daos.kt
│   └── OseiDatabase.kt
├── domain/
│   └── Models.kt
├── repository/
│   └── BrowserRepository.kt
├── security/
│   ├── LinkNavigationPolicy.kt # Keeps HTTP/HTTPS & intent:// web fallbacks in-app
│   ├── PrivateBrowsingPolicy.kt
│   ├── UrlValidator.kt
│   ├── TrackerBlocker.kt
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
    ├── DownloadsScreen.kt
    └── SitePermissionsScreen.kt
```

## Features & Audited Security Guarantees

- **Full in-app browsing (no accidental Chrome redirects):** `LinkNavigationPolicy.kt` keeps all valid `http://` and `https://` links, server redirects, and `intent://` links containing `S.browser_fallback_url` or `scheme=http/https` inside Osei Browser. `target="_blank"` and user-initiated `window.open` links open inside new Osei Browser tabs via `WebChromeClient.onCreateWindow` (while unsolicited pop-ups remain blocked when enabled).
- **External `ACTION_VIEW` audit:** Zero `com.android.chrome` launches exist anywhere in the codebase. `MainActivity` only receives incoming `http`/`https` links; `OseiDownloadManager.openDownloadedFile` only opens local `content://` or `file://` downloads; `BrowserScreen` only launches `mailto:`, `tel:`, `sms:`, or `geo:` after explicit user confirmation.
- **Navigation controls & Android Back:** `AddressBar` provides omnibox search/address, HTTPS indicator, Refresh/Stop, Tab Switcher badge, and Menu (Bookmarks, History, Downloads, Settings, Desktop site, Find in page, Share, Copy Link, Print/PDF). `BottomToolbar` provides 1-tap Back, Forward, Home, New Tab, and Tab Switcher. `BackHandler` handles fullscreen video exit, find bar dismissal, `WebView.goBack()`, and Home fallback; `doUpdateVisitedHistory` keeps SPA routes (Google, YouTube, Facebook, WhatsApp Web) synced.
- **HTML5 video & media:** `onShowCustomView` / `onHideCustomView` render supported fullscreen HTML5 videos in an edge-to-edge overlay with transient system-bar hiding and landscape rotation (`SCREEN_ORIENTATION_SENSOR_LANDSCAPE`, restored on exit). `mediaPlaybackRequiresUserGesture = true`, and camera/microphone/location requests always require explicit user approval. *Note: DRM-restricted streaming services or websites that require native apps may not play in standard Android WebView, and WhatsApp Web generally requires toggling **Desktop site** from the browser menu.*
- **Redirect-safe tab loading:** `BrowserTab.navigationToken` prevents `AndroidView.update` from calling `loadUrl()` repeatedly during redirects such as `google.com` → `www.google.com`.
- **Isolated private browsing (API 28+):** `PrivateBrowserActivity` runs in a dedicated `:private` OS process with `WebView.setDataDirectorySuffix("osei_private")` called before any WebView initialization and `FLAG_SECURE` enabled. Closing private mode wipes the isolated private directory without touching normal browsing cookies or storage. On API 24–27 (where Android does not support separate WebView data directories), private tabs never save history, bookmarks, form data, or DOM storage, and exiting private tabs never destroys normal session cookies. Private browsing never claims complete network anonymity.
- **Normal tab recovery:** Normal tabs are automatically persisted to DataStore (`SAVED_TABS_JSON`) and restored on app restart. Incognito tabs are strictly excluded from export and restore.
- **Strict SSL handling:** `onReceivedSslError` always calls `handler.cancel()`. Invalid certificates are never bypassed.
- **Safe Browsing & HTTPS upgrade:** Safe Browsing is enabled, mixed content is disallowed, and optional HTTP-to-HTTPS upgrades include a per-host loop guard.
- **No JavaScript bridge:** `addJavascriptInterface` is never attached to untrusted web content.
- **Hardened WebView:** `allowFileAccess = false`, `allowContentAccess = false`, `allowFileAccessFromFileURLs = false`, `allowUniversalAccessFromFileURLs = false`, `mixedContentMode = MIXED_CONTENT_NEVER_ALLOW`, `safeBrowsingEnabled = true`.
- **Safe downloads & traversal defense:** High-risk executable extensions trigger explicit warnings; filenames (`sanitizeFilename`) and target subdirectories (`sanitizeSubDirectory`) strip control characters and `..` / `.` traversal segments.
- **Permission & upload lifecycle hardening:** Website location, camera, and microphone requests always require explicit user approval (never auto-granted), pass both grant and deny callbacks when OS runtime permissions are rejected, clear stale prompts on cancel/hide, and wrap file chooser launches in `try/catch` to avoid leaked `ValueCallback`s.

## Gradle Wrapper & GitHub Actions CI

This project ships with the official **Gradle 8.11.1 wrapper**:
- `gradlew`
- `gradlew.bat`
- `gradle/wrapper/gradle-wrapper.jar` (SHA-256: `2db75c40782f5e8ba1fc278a5574bab070adccb2d21ca5a6e5ed840888448046`)
- `gradle/wrapper/gradle-wrapper.properties`

Continuous integration is configured in `.github/workflows/android-ci.yml`, running:
1. `./gradlew testDebugUnitTest --stacktrace --no-daemon`
2. `./gradlew lintDebug --stacktrace --no-daemon`
3. `./gradlew assembleDebug --stacktrace --no-daemon`
4. `./gradlew bundleRelease --stacktrace --no-daemon` (automatically signed when GitHub Secrets `OSEI_KEYSTORE_BASE64`, `OSEI_KEYSTORE_PASSWORD`, `OSEI_KEY_ALIAS`, and `OSEI_KEY_PASSWORD` are configured; unsigned otherwise).

## Local Build Instructions (Requires JDK 17 + Android SDK 35)

```bash
# 1. Run unit tests
./gradlew testDebugUnitTest

# 2. Run Android Lint
./gradlew lintDebug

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

## Build Verification Status

This source tree was audited and updated inside a Node.js web workspace without Java, Gradle, or the Android SDK. **No Android APK/AAB compilation or Gradle/JUnit test execution has been run here.** Push to GitHub to run `.github/workflows/android-ci.yml`, or open the archive in Android Studio (JDK 17 + Android SDK 35) to run the Gradle commands above.
