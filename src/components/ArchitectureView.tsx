const ARCHITECTURE_LAYERS = [
  {
    name: 'ui · components · navigation · settings',
    role: 'Jetpack Compose & Material 3 presentation layer',
    detail:
      'HomeScreen, BrowserScreen (Find in Page, Share, Copy Link, Print/PDF), TabsScreen, BookmarksScreen, HistoryScreen, DownloadsScreen, SitePermissionsScreen, and SettingsScreen with editable homepage/download folder dialogs.',
  },
  {
    name: 'browser',
    role: 'BrowserViewModel, BrowserTabManager & OseiWebViewFactory',
    detail:
      'Manages StateFlow tab state, token-guarded redirects (preventing Google/YouTube reload loops), target="_blank" new-tab creation via onCreateWindow, SPA history updates (doUpdateVisitedHistory), HTML5 fullscreen video with landscape rotation, BackHandler navigation, normal-only tab persistence/recovery, and API 28+ process-isolated private browsing.',
  },
  {
    name: 'security',
    role: 'LinkNavigationPolicy, PrivateBrowsingPolicy, UrlValidator, TrackerBlocker & SecurityManager',
    detail:
      'Keeps all valid HTTP/HTTPS browsing and intent:// web fallbacks inside Osei Browser (never launching Chrome), confirms mailto/tel/sms/geo externally, blocks unsafe schemes, enforces API 28+ private process isolation, blocks trackers, enforces fail-closed SSL errors, prevents download traversal, and registers zero JS bridges.',
  },
  {
    name: 'downloads',
    role: 'OseiDownloadManager',
    detail:
      'Wraps Android DownloadManager with BroadcastReceiver completion updates, Cursor progress polling, unsafe file warnings, and FileProvider opening.',
  },
  {
    name: 'database · repository · data · domain',
    role: 'Room persistence, DataStore preferences & manual DI',
    detail:
      'BookmarkEntity, HistoryEntity, DownloadEntity, and SitePermissionEntity with parameterized Room DAOs. History recording strictly skips private tabs. AppContainer wires dependencies cleanly.',
  },
];

const SECURITY_CONTROLS = [
  {
    control: 'Invalid SSL certificates',
    implementation: 'WebViewClient.onReceivedSslError always calls handler.cancel() with no bypass button.',
  },
  {
    control: 'URL scheme allowlisting',
    implementation: 'Only http:// and https:// load inside WebView; mailto/tel/sms/geo prompt before leaving.',
  },
  {
    control: 'JavaScript bridge',
    implementation: 'No addJavascriptInterface bindings exist anywhere in the codebase.',
  },
  {
    control: 'File and content access',
    implementation: 'allowFileAccess, allowContentAccess, and file-URL universal access are disabled.',
  },
  {
    control: 'Mixed content & Safe Browsing',
    implementation: 'MIXED_CONTENT_NEVER_ALLOW and Safe Browsing metadata are enabled by default.',
  },
  {
    control: 'Isolated private browsing (API 28+)',
    implementation: 'PrivateBrowserActivity runs in :private with setDataDirectorySuffix("osei_private") and FLAG_SECURE. API 24–27 keeps normal cookies intact.',
  },
  {
    control: 'Cloud backup exclusion',
    implementation: 'data_extraction_rules.xml excludes Room history and DataStore settings from cloud backups.',
  },
];

const PARITY_ROWS = [
  {
    capability: 'UI, Light/Dark & Incognito theme',
    android: 'Compose Material 3',
    preview: 'Live interactive preview',
  },
  {
    capability: 'Multi-tab & private session wipe',
    android: 'BrowserTabManager + WebView',
    preview: 'Interactive state + localStorage',
  },
  {
    capability: 'Bookmarks & History persistence',
    android: 'Room Database (SQLite)',
    preview: 'localStorage persistence',
  },
  {
    capability: 'Real website rendering',
    android: 'Native Android WebView (loadUrl)',
    preview: 'Live header inspector (no iframe)',
  },
  {
    capability: 'SSL error blocking & HTTPS check',
    android: 'WebViewClient fail-closed',
    preview: 'Server HEAD header inspection',
  },
  {
    capability: 'File downloads',
    android: 'Android DownloadManager',
    preview: 'Real streaming download of project ZIP',
  },
  {
    capability: 'APK compilation & JUnit tests',
    android: 'Run locally via Gradle',
    preview: 'Not executed (no Android SDK here)',
  },
];

export function ArchitectureView() {
  return (
    <section className="mx-auto max-w-6xl px-4 sm:px-6 py-8 space-y-12">
      <div className="pb-6 border-b border-slate-200 dark:border-slate-800">
        <h1 className="text-2xl sm:text-3xl font-semibold tracking-tight text-slate-900 dark:text-slate-100">
          Architecture & Security Design
        </h1>
        <p className="mt-2 max-w-3xl text-sm sm:text-base text-slate-600 dark:text-slate-400">
          Clean layered Kotlin architecture for <span className="font-mono text-slate-900 dark:text-slate-200">com.osei.browser</span>, separating WebView engine logic, process-isolated private browsing, security policy, Room storage, and Material 3 UI.
        </p>
      </div>

      <div>
        <h2 className="text-lg font-semibold text-slate-900 dark:text-slate-100 mb-4">
          01. Package Layers
        </h2>
        <div className="divide-y divide-slate-200 dark:divide-slate-800 border-t border-b border-slate-200 dark:border-slate-800">
          {ARCHITECTURE_LAYERS.map((layer) => (
            <div key={layer.name} className="py-5 grid grid-cols-1 md:grid-cols-12 gap-3 md:gap-6">
              <div className="md:col-span-4">
                <div className="font-mono text-sm font-medium text-blue-700 dark:text-blue-400">
                  {layer.name}
                </div>
                <div className="mt-0.5 text-xs text-slate-500 dark:text-slate-400">{layer.role}</div>
              </div>
              <p className="md:col-span-8 text-sm text-slate-700 dark:text-slate-300 leading-relaxed">
                {layer.detail}
              </p>
            </div>
          ))}
        </div>
      </div>

      <div>
        <h2 className="text-lg font-semibold text-slate-900 dark:text-slate-100 mb-4">
          02. Hardened Security Controls
        </h2>
        <div className="grid grid-cols-1 md:grid-cols-2 gap-x-8 gap-y-6">
          {SECURITY_CONTROLS.map((item) => (
            <div key={item.control} className="pb-4 border-b border-slate-200 dark:border-slate-800">
              <h3 className="text-sm font-semibold text-slate-900 dark:text-slate-100">
                {item.control}
              </h3>
              <p className="mt-1 text-sm text-slate-600 dark:text-slate-400 leading-relaxed">
                {item.implementation}
              </p>
            </div>
          ))}
        </div>
      </div>

      <div>
        <h2 className="text-lg font-semibold text-slate-900 dark:text-slate-100 mb-4">
          03. Environment Capability Matrix
        </h2>
        <div className="overflow-x-auto border border-slate-200 dark:border-slate-800 rounded-xl bg-white dark:bg-slate-900">
          <table className="w-full text-sm text-left border-collapse">
            <thead>
              <tr className="border-b border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-950/60">
                <th className="py-3 px-4 font-semibold text-slate-900 dark:text-slate-100">Capability</th>
                <th className="py-3 px-4 font-semibold text-slate-900 dark:text-slate-100">Android Project</th>
                <th className="py-3 px-4 font-semibold text-slate-900 dark:text-slate-100">Web Preview</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-200 dark:divide-slate-800">
              {PARITY_ROWS.map((row) => (
                <tr key={row.capability}>
                  <td className="py-3 px-4 text-slate-900 dark:text-slate-100 font-medium">{row.capability}</td>
                  <td className="py-3 px-4 text-slate-600 dark:text-slate-300">{row.android}</td>
                  <td className="py-3 px-4 text-slate-600 dark:text-slate-300">{row.preview}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </section>
  );
}
