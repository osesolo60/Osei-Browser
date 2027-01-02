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

export type SitePermissionType =
  | 'Location'
  | 'Camera'
  | 'Microphone'
  | 'Pop-ups'
  | 'Notifications'
  | 'Autoplay'
  | 'JavaScript'
  | 'Cookies'
  | 'Desktop site';

export const SITE_PERMISSION_TYPES: SitePermissionType[] = [
  'Location',
  'Camera',
  'Microphone',
  'Pop-ups',
  'Notifications',
  'Autoplay',
  'JavaScript',
  'Cookies',
  'Desktop site',
];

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
  showBookmarksBar: boolean;
  wideReaderLayout: boolean;
  autoplayMedia: boolean;
  textSizePercent: number;
  customThemeWallpaper?: string;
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

export type PageInlineNode =
  | { type: 'text'; text: string }
  | { type: 'bold'; text: string }
  | { type: 'italic'; text: string }
  | { type: 'code'; text: string }
  | { type: 'link'; text: string; href: string };

export type PageBlock =
  | { type: 'heading'; level: 1 | 2 | 3 | 4; text: string }
  | { type: 'paragraph'; inlines: PageInlineNode[] }
  | { type: 'list'; ordered: boolean; items: PageInlineNode[][] }
  | { type: 'blockquote'; text: string }
  | { type: 'code'; text: string }
  | { type: 'image'; src: string; alt: string; href?: string }
  | { type: 'linkCard'; title: string; href: string; description?: string; image?: string; host?: string };

export interface PageLinkItem {
  text: string;
  href: string;
}

export interface SearchResultItem {
  title: string;
  url: string;
  host: string;
  snippet: string;
}

export interface RenderedPage {
  kind: 'page' | 'search' | 'error';
  requestedUrl: string;
  finalUrl: string;
  host: string;
  isHttps: boolean;
  status: number | null;
  title: string;
  siteName?: string;
  description?: string;
  faviconUrl?: string;
  heroImageUrl?: string;
  navLinks: PageLinkItem[];
  blocks: PageBlock[];
  searchQuery?: string;
  searchEngineUsed?: string;
  searchResults: SearchResultItem[];
  blockedBySite?: boolean;
  error?: string;
}

export type AiModeTask = 'chat' | 'summarize' | 'explain' | 'write';

export interface AiPageContext {
  title: string;
  url: string;
  text: string;
}

export interface AiSource {
  title: string;
  url: string;
  host: string;
}

export interface AiTurn {
  id: string;
  question: string;
  answer?: string;
  sources: AiSource[];
  loading: boolean;
  error?: string;
  mode?: AiModeTask;
  model?: string;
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

export type AppSection = 'browser' | 'source' | 'architecture' | 'build' | 'account';
