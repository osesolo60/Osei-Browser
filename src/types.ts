export type SearchEngineId = 'duckduckgo' | 'google' | 'brave' | 'bing' | 'startpage';

export interface SearchEngine {
  id: SearchEngineId;
  name: string;
  queryTemplate: string;
  homeUrl: string;
}

export const SEARCH_ENGINES: SearchEngine[] = [
  { id: 'duckduckgo', name: 'DuckDuckGo', queryTemplate: 'https://duckduckgo.com/?q=%s', homeUrl: 'https://duckduckgo.com' },
  { id: 'google', name: 'Google', queryTemplate: 'https://www.google.com/search?q=%s', homeUrl: 'https://www.google.com' },
  { id: 'brave', name: 'Brave Search', queryTemplate: 'https://search.brave.com/search?q=%s', homeUrl: 'https://search.brave.com' },
  { id: 'bing', name: 'Bing', queryTemplate: 'https://www.bing.com/search?q=%s', homeUrl: 'https://www.bing.com' },
  { id: 'startpage', name: 'Startpage', queryTemplate: 'https://www.startpage.com/do/search?query=%s', homeUrl: 'https://www.startpage.com' },
];

export type ThemeMode = 'light' | 'dark' | 'system';

export interface BrowserTab {
  id: string;
  url: string;
  title: string;
  isIncognito: boolean;
  historyStack: string[];
  historyIndex: number;
  isDesktopMode: boolean;
  lastAccessedAt: number;
}

export interface BookmarkItem {
  id: string;
  title: string;
  url: string;
  folder: string;
  createdAt: number;
}

export interface HistoryItem {
  id: string;
  title: string;
  url: string;
  visitedAt: number;
}

export interface DownloadItem {
  id: string;
  filename: string;
  url: string;
  receivedBytes: number;
  totalBytes: number | null;
  status: 'running' | 'completed' | 'failed';
  error?: string;
  createdAt: number;
}

export interface ShortcutItem {
  id: string;
  title: string;
  url: string;
  monogram: string;
}

export type SitePermissionType = 'Location' | 'Camera' | 'Microphone';

export interface SitePermissionItem {
  id: string;
  host: string;
  type: SitePermissionType;
  allowed: boolean;
  updatedAt: number;
}

export interface BrowserSettings {
  searchEngine: SearchEngineId;
  homepageUrl: string;
  themeMode: ThemeMode;
  downloadDirectory: string;
  desktopSiteDefault: boolean;
  textSizePercent: number;
  javascriptEnabled: boolean;
  cookiesEnabled: boolean;
  blockThirdPartyCookies: boolean;
  blockPopups: boolean;
  doNotTrack: boolean;
  blockTrackers: boolean;
  httpsUpgradeEnabled: boolean;
  blockUnsafeDownloads: boolean;
  saveHistory: boolean;
}

export interface UrlInspectionResult {
  url: string;
  host: string;
  isHttps: boolean;
  reachable: boolean;
  status: number | null;
  redirectLocation: string | null;
  hstsEnabled: boolean;
  contentType: string | null;
  error?: string;
}

export interface AndroidFileEntry {
  path: string;
  size: number;
  lines: number;
  category: string;
}

export interface AndroidFilesPayload {
  root: string;
  packageName: string;
  fileCount: number;
  totalLines: number;
  totalBytes: number;
  files: AndroidFileEntry[];
}

export type AppSection = 'browser' | 'source' | 'architecture' | 'build';
