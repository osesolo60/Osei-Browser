import { useEffect, useRef, useState } from 'react';
import { Download } from 'lucide-react';
import {
  AppSection,
  BookmarkItem,
  BrowserSettings,
  DownloadItem,
  HistoryItem,
  ShortcutItem,
  SitePermissionItem,
} from './types';
import { useAuth } from './context/AuthContext';
import {
  clearSyncedHistory,
  deleteSyncedBookmark,
  deleteSyncedHistoryItem,
  loadSyncedBookmarks,
  loadSyncedHistory,
  loadUserPreferences,
  saveSyncedBookmark,
  saveSyncedHistoryItem,
  saveUserPreferences,
} from './services/userDataService';
import { BrowserPreview } from './components/BrowserPreview';
import { SourceExplorer } from './components/SourceExplorer';
import { ArchitectureView } from './components/ArchitectureView';
import { BuildGuideView } from './components/BuildGuideView';
import { AccountPanel } from './components/AccountPanel';
import { AuthModal, type AuthScreenMode } from './components/AuthModal';

const STORAGE_KEYS = {
  settings: 'osei_browser_settings_v1',
  bookmarks: 'osei_browser_bookmarks_v1',
  history: 'osei_browser_history_v1',
  shortcuts: 'osei_browser_shortcuts_v1',
  downloads: 'osei_browser_downloads_v1',
  permissions: 'osei_browser_permissions_v1',
};

const DEFAULT_SETTINGS: BrowserSettings = {
  searchEngine: 'duckduckgo',
  homepageUrl: 'osei://home',
  themeMode: 'system',
  downloadDirectory: 'Downloads/OseiBrowser',
  desktopSiteDefault: false,
  showBookmarksBar: true,
  wideReaderLayout: false,
  autoplayMedia: false,
  textSizePercent: 100,
  javascriptEnabled: true,
  cookiesEnabled: true,
  blockThirdPartyCookies: true,
  blockPopups: true,
  doNotTrack: true,
  blockTrackers: true,
  httpsUpgradeEnabled: true,
  blockUnsafeDownloads: true,
  saveHistory: true,
};

const DEFAULT_SHORTCUTS: ShortcutItem[] = [
  { id: 'ais', title: 'Google AI Studio', url: 'https://aistudio.google.com', monogram: 'AI' },
  { id: 'wiki', title: 'Wikipedia', url: 'https://www.wikipedia.org', monogram: 'W' },
  { id: 'bbc', title: 'BBC News', url: 'https://www.bbc.com', monogram: 'B' },
  { id: 'gh', title: 'GitHub', url: 'https://github.com', monogram: 'G' },
  { id: 'mdn', title: 'MDN Docs', url: 'https://developer.mozilla.org', monogram: 'M' },
  { id: 'ddg', title: 'DuckDuckGo', url: 'https://duckduckgo.com', monogram: 'D' },
  { id: 'so', title: 'Stack Overflow', url: 'https://stackoverflow.com', monogram: 'S' },
  { id: 'ad', title: 'Android Dev', url: 'https://developer.android.com', monogram: 'A' },
];

function readJson<T>(key: string, fallback: T): T {
  try {
    const raw = window.localStorage.getItem(key);
    return raw ? (JSON.parse(raw) as T) : fallback;
  } catch {
    return fallback;
  }
}

export default function App() {
  const { user, profile, authReady } = useAuth();
  const [section, setSection] = useState<AppSection>('browser');
  const [authModalOpen, setAuthModalOpen] = useState(false);
  const [authModalMode, setAuthModalMode] = useState<AuthScreenMode>('signin');
  const [settings, setSettings] = useState<BrowserSettings>(() => ({
    ...DEFAULT_SETTINGS,
    ...readJson<Partial<BrowserSettings>>(STORAGE_KEYS.settings, {}),
  }));
  const [bookmarks, setBookmarks] = useState<BookmarkItem[]>(() =>
    readJson<BookmarkItem[]>(STORAGE_KEYS.bookmarks, [])
  );
  const [history, setHistory] = useState<HistoryItem[]>(() =>
    readJson<HistoryItem[]>(STORAGE_KEYS.history, [])
  );
  const [shortcuts, setShortcuts] = useState<ShortcutItem[]>(() =>
    readJson<ShortcutItem[]>(STORAGE_KEYS.shortcuts, DEFAULT_SHORTCUTS)
  );
  const [downloads, setDownloads] = useState<DownloadItem[]>(() =>
    readJson<DownloadItem[]>(STORAGE_KEYS.downloads, [])
  );
  const [sitePermissions, setSitePermissions] = useState<SitePermissionItem[]>(() =>
    readJson<SitePermissionItem[]>(STORAGE_KEYS.permissions, [])
  );
  const [downloadingZip, setDownloadingZip] = useState(false);

  const cloudSyncActive = Boolean(
    authReady && user && user.emailVerified && (profile ? profile.syncEnabled : true)
  );
  const syncedUidRef = useRef<string | null>(null);
  const prevUserUidRef = useRef<string | null>(null);
  const prefsHydratedRef = useRef(false);

  const openAuthModal = (mode: AuthScreenMode = 'signin') => {
    setAuthModalMode(mode);
    setAuthModalOpen(true);
  };

  // Sync light/dark class on <html>
  useEffect(() => {
    const root = document.documentElement;
    const apply = () => {
      const prefersDark = window.matchMedia('(prefers-color-scheme: dark)').matches;
      const shouldDark =
        settings.themeMode === 'dark' || (settings.themeMode === 'system' && prefersDark);
      root.classList.toggle('dark', shouldDark);
    };
    apply();
    const mq = window.matchMedia('(prefers-color-scheme: dark)');
    mq.addEventListener('change', apply);
    return () => mq.removeEventListener('change', apply);
  }, [settings.themeMode]);

  // Isolate per-user state cleanly on sign-in, email verification, and sign-out
  useEffect(() => {
    if (!authReady) return;

    const currentUid = user?.uid ?? null;
    if (prevUserUidRef.current && prevUserUidRef.current !== currentUid) {
      // Clear previous account's in-memory data immediately to prevent cross-user leakage
      syncedUidRef.current = null;
      prefsHydratedRef.current = false;
      setBookmarks(currentUid ? [] : readJson<BookmarkItem[]>(STORAGE_KEYS.bookmarks, []));
      setHistory(currentUid ? [] : readJson<HistoryItem[]>(STORAGE_KEYS.history, []));
      setSettings(
        currentUid
          ? DEFAULT_SETTINGS
          : { ...DEFAULT_SETTINGS, ...readJson<Partial<BrowserSettings>>(STORAGE_KEYS.settings, {}) }
      );
    }
    prevUserUidRef.current = currentUid;

    if (!cloudSyncActive || !currentUid) {
      syncedUidRef.current = null;
      prefsHydratedRef.current = false;
      return;
    }

    if (syncedUidRef.current === currentUid) return;
    syncedUidRef.current = currentUid;
    let active = true;

    void Promise.all([
      loadSyncedBookmarks(currentUid),
      loadSyncedHistory(currentUid),
      loadUserPreferences(currentUid),
    ])
      .then(([remoteBookmarks, remoteHistory, remotePrefs]) => {
        if (!active || syncedUidRef.current !== currentUid) return;
        setBookmarks(remoteBookmarks);
        setHistory(remoteHistory);
        if (remotePrefs) {
          setSettings((prev) => ({ ...DEFAULT_SETTINGS, ...prev, ...remotePrefs }));
        }
        prefsHydratedRef.current = true;
      })
      .catch(() => {
        prefsHydratedRef.current = true;
      });

    return () => {
      active = false;
    };
  }, [authReady, user?.uid, cloudSyncActive]);

  // Persist guest data locally only when NOT signed into an account
  useEffect(() => {
    if (user) return;
    window.localStorage.setItem(STORAGE_KEYS.settings, JSON.stringify(settings));
  }, [settings, user]);

  useEffect(() => {
    if (user) return;
    window.localStorage.setItem(STORAGE_KEYS.bookmarks, JSON.stringify(bookmarks));
  }, [bookmarks, user]);

  useEffect(() => {
    if (user) return;
    window.localStorage.setItem(STORAGE_KEYS.history, JSON.stringify(history));
  }, [history, user]);

  useEffect(() => {
    window.localStorage.setItem(STORAGE_KEYS.shortcuts, JSON.stringify(shortcuts));
  }, [shortcuts]);

  useEffect(() => {
    window.localStorage.setItem(STORAGE_KEYS.downloads, JSON.stringify(downloads));
  }, [downloads]);

  useEffect(() => {
    window.localStorage.setItem(STORAGE_KEYS.permissions, JSON.stringify(sitePermissions));
  }, [sitePermissions]);

  // Debounced cloud preferences sync for verified accounts (never writes per keystroke)
  useEffect(() => {
    if (!cloudSyncActive || !user || !prefsHydratedRef.current) return;
    const uid = user.uid;
    const timer = window.setTimeout(() => {
      void saveUserPreferences(uid, settings).catch(() => {});
    }, 1200);
    return () => window.clearTimeout(timer);
  }, [settings, cloudSyncActive, user]);

  const handleDownloadProjectZip = async () => {
    if (downloadingZip) return;
    setDownloadingZip(true);
    const id = `dl-${Date.now()}`;
    const filename = 'OseiBrowser-Android.zip';
    setDownloads((prev) => [
      {
        id,
        filename,
        url: '/api/download-project',
        receivedBytes: 0,
        totalBytes: null,
        status: 'running',
        createdAt: Date.now(),
      },
      ...prev,
    ]);

    try {
      const response = await fetch(`/api/download-project?ts=${Date.now()}`, {
        cache: 'no-store',
      });
      if (!response.ok) {
        throw new Error('Server failed to create project ZIP.');
      }
      const totalHeader = response.headers.get('content-length');
      const totalBytes = totalHeader ? Number(totalHeader) : null;
      const reader = response.body?.getReader();

      if (reader) {
        const chunks: BlobPart[] = [];
        let received = 0;
        while (true) {
          const { done, value } = await reader.read();
          if (done) break;
          chunks.push(value);
          received += value.byteLength;
          setDownloads((prev) =>
            prev.map((d) =>
              d.id === id ? { ...d, receivedBytes: received, totalBytes } : d
            )
          );
        }
        const blob = new Blob(chunks, { type: 'application/zip' });
        const blobUrl = URL.createObjectURL(blob);
        const anchor = document.createElement('a');
        anchor.href = blobUrl;
        anchor.download = filename;
        document.body.appendChild(anchor);
        anchor.click();
        anchor.remove();
        window.setTimeout(() => URL.revokeObjectURL(blobUrl), 5000);

        setDownloads((prev) =>
          prev.map((d) =>
            d.id === id
              ? { ...d, status: 'completed', receivedBytes: received, totalBytes: totalBytes ?? received }
              : d
          )
        );
      } else {
        const blob = await response.blob();
        const blobUrl = URL.createObjectURL(blob);
        const anchor = document.createElement('a');
        anchor.href = blobUrl;
        anchor.download = filename;
        document.body.appendChild(anchor);
        anchor.click();
        anchor.remove();
        window.setTimeout(() => URL.revokeObjectURL(blobUrl), 5000);

        setDownloads((prev) =>
          prev.map((d) =>
            d.id === id
              ? { ...d, status: 'completed', receivedBytes: blob.size, totalBytes: blob.size }
              : d
          )
        );
      }
    } catch (err) {
      setDownloads((prev) =>
        prev.map((d) =>
          d.id === id
            ? {
                ...d,
                status: 'failed',
                error: err instanceof Error ? err.message : 'Download failed.',
              }
            : d
        )
      );
    } finally {
      setDownloadingZip(false);
    }
  };

  const navItems: { id: AppSection; label: string }[] = [
    { id: 'browser', label: 'Browser' },
    { id: 'source', label: 'Source Code' },
    { id: 'architecture', label: 'Architecture' },
    { id: 'build', label: 'Build Guide' },
    { id: 'account', label: user ? 'Account' : 'Sign In' },
  ];

  return (
    <div className="min-h-screen flex flex-col bg-slate-50 dark:bg-slate-950 text-slate-900 dark:text-slate-100 transition-colors">
      {/* Strict 3-Zone Top Bar */}
      <header className="sticky top-0 z-40 h-16 px-4 sm:px-6 flex items-center justify-between gap-8 border-b border-slate-200 dark:border-slate-800 bg-white/95 dark:bg-slate-900/95 backdrop-blur-sm">
        <a
          href="#browser"
          onClick={(e) => {
            e.preventDefault();
            setSection('browser');
          }}
          className="text-lg font-bold tracking-tight text-slate-900 dark:text-slate-100 whitespace-nowrap shrink-0"
        >
          Osei Browser
        </a>

        <nav className="hidden md:flex items-center gap-6 text-sm font-medium">
          {navItems.map((item) => (
            <button
              key={item.id}
              type="button"
              onClick={() => setSection(item.id)}
              className={`py-1 whitespace-nowrap shrink-0 transition-colors border-b-2 cursor-pointer ${
                section === item.id
                  ? 'border-blue-700 dark:border-blue-400 text-slate-900 dark:text-slate-100'
                  : 'border-transparent text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-100'
              }`}
            >
              {item.label}
            </button>
          ))}
        </nav>

        <button
          type="button"
          onClick={handleDownloadProjectZip}
          disabled={downloadingZip}
          className="inline-flex items-center gap-2 px-4 py-2 text-xs font-medium text-white bg-blue-700 hover:bg-blue-800 disabled:opacity-60 rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer"
        >
          <Download className="w-3.5 h-3.5" />
          <span>{downloadingZip ? 'Preparing...' : 'Download ZIP'}</span>
        </button>
      </header>

      {/* Mobile section nav */}
      <nav className="flex md:hidden items-center gap-4 px-4 py-2.5 border-b border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 overflow-x-auto text-sm font-medium">
        {navItems.map((item) => (
          <button
            key={item.id}
            type="button"
            onClick={() => setSection(item.id)}
            className={`whitespace-nowrap shrink-0 pb-0.5 border-b-2 cursor-pointer ${
              section === item.id
                ? 'border-blue-700 dark:border-blue-400 text-slate-900 dark:text-slate-100'
                : 'border-transparent text-slate-600 dark:text-slate-400'
            }`}
          >
            {item.label}
          </button>
        ))}
      </nav>

      <main className="flex-1">
        {section === 'browser' && (
          <BrowserPreview
            settings={settings}
            onUpdateSettings={(patch) => setSettings((prev) => ({ ...prev, ...patch }))}
            onResetSettings={() => setSettings(DEFAULT_SETTINGS)}
            bookmarks={bookmarks}
            onAddBookmark={(title, url, folder) => {
              if (bookmarks.some((b) => b.url === url)) return;
              const newItem: BookmarkItem = {
                id: `bm-${Date.now()}`,
                title,
                url,
                folder,
                createdAt: Date.now(),
              };
              setBookmarks((prev) => (prev.some((b) => b.url === url) ? prev : [newItem, ...prev]));
              if (cloudSyncActive && user) {
                void saveSyncedBookmark(user.uid, newItem, true).catch(() => {});
              }
            }}
            onUpdateBookmark={(id, title, url, folder) => {
              setBookmarks((prev) =>
                prev.map((b) => (b.id === id ? { ...b, title, url, folder } : b))
              );
              if (cloudSyncActive && user) {
                void saveSyncedBookmark(
                  user.uid,
                  { id, title, url, folder, createdAt: Date.now() },
                  false
                ).catch(() => {});
              }
            }}
            onDeleteBookmark={(id) => {
              setBookmarks((prev) => prev.filter((b) => b.id !== id));
              if (cloudSyncActive && user) {
                void deleteSyncedBookmark(user.uid, id).catch(() => {});
              }
            }}
            history={history}
            onRecordHistory={(title, url, isIncognito) => {
              if (isIncognito) return;
              const entry: HistoryItem = {
                id: `hist-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
                title,
                url,
                visitedAt: Date.now(),
              };
              setHistory((prev) => [entry, ...prev.slice(0, 199)]);
              if (cloudSyncActive && user) {
                void saveSyncedHistoryItem(user.uid, entry).catch(() => {});
              }
            }}
            onDeleteHistory={(id) => {
              setHistory((prev) => prev.filter((h) => h.id !== id));
              if (cloudSyncActive && user) {
                void deleteSyncedHistoryItem(user.uid, id).catch(() => {});
              }
            }}
            onClearHistory={() => {
              setHistory([]);
              if (cloudSyncActive && user) {
                void clearSyncedHistory(user.uid).catch(() => {});
              }
            }}
            shortcuts={shortcuts}
            onAddShortcut={(title, url) =>
              setShortcuts((prev) => [
                ...prev,
                {
                  id: `sc-${Date.now()}`,
                  title,
                  url,
                  monogram: (title.trim()[0] ?? 'W').toUpperCase(),
                },
              ])
            }
            onDeleteShortcut={(id) =>
              setShortcuts((prev) => prev.filter((s) => s.id !== id))
            }
            downloads={downloads}
            sitePermissions={sitePermissions}
            onUpsertPermission={(host, type, allowed) =>
              setSitePermissions((prev) => {
                const normalized = host.trim().toLowerCase().replace(/^https?:\/\//, '').split('/')[0];
                if (!normalized) return prev;
                const existing = prev.find((p) => p.host === normalized && p.type === type);
                if (existing) {
                  return prev.map((p) =>
                    p.id === existing.id ? { ...p, allowed, updatedAt: Date.now() } : p
                  );
                }
                return [
                  { id: `perm-${Date.now()}`, host: normalized, type, allowed, updatedAt: Date.now() },
                  ...prev,
                ];
              })
            }
            onDeletePermission={(id) =>
              setSitePermissions((prev) => prev.filter((p) => p.id !== id))
            }
            onClearPermissions={() => setSitePermissions([])}
            onStartZipDownload={handleDownloadProjectZip}
            onDeleteDownload={(id) =>
              setDownloads((prev) => prev.filter((d) => d.id !== id))
            }
            onClearDownloads={() => setDownloads([])}
            onClearBrowsingData={(opts) => {
              if (opts.history) {
                setHistory([]);
                if (cloudSyncActive && user) void clearSyncedHistory(user.uid).catch(() => {});
              }
              if (opts.bookmarks) setBookmarks([]);
              if (opts.downloads) setDownloads([]);
              if (opts.permissions) setSitePermissions([]);
            }}
            onOpenAccount={() => setSection('account')}
            onOpenAuth={openAuthModal}
          />
        )}
        {section === 'source' && (
          <SourceExplorer
            onDownloadZip={handleDownloadProjectZip}
            downloadingZip={downloadingZip}
          />
        )}
        {section === 'architecture' && <ArchitectureView />}
        {section === 'build' && (
          <BuildGuideView
            onDownloadZip={handleDownloadProjectZip}
            downloadingZip={downloadingZip}
          />
        )}
        {section === 'account' && (
          <AccountPanel
            onOpenAuth={openAuthModal}
            onBackToBrowser={() => setSection('browser')}
            onSearchEngineSynced={(engine) =>
              setSettings((prev) => ({ ...prev, searchEngine: engine }))
            }
          />
        )}
      </main>

      <footer className="border-t border-slate-200 dark:border-slate-800 px-4 sm:px-6 py-4 text-xs text-slate-500 dark:text-slate-400 flex flex-wrap items-center justify-between gap-2">
        <span>Osei Browser · com.osei.browser · Android Kotlin &amp; Jetpack Compose</span>
        <span>Download the project archive to compile and test in Android Studio.</span>
      </footer>

      <AuthModal
        open={authModalOpen}
        initialMode={authModalMode}
        onClose={() => setAuthModalOpen(false)}
        onSuccess={() => {
          setSection('account');
        }}
      />
    </div>
  );
}
