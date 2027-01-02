import { FormEvent, useEffect, useMemo, useRef, useState } from 'react';
import {
  ArrowLeft,
  ArrowRight,
  Bookmark,
  BookmarkCheck,
  Check,
  Copy,
  Download,
  EyeOff,
  History,
  Home,
  Lock,
  LockOpen,
  Mic,
  Monitor,
  Plus,
  Printer,
  RefreshCw,
  RotateCcw,
  Search,
  Settings,
  Share2,
  SlidersHorizontal,
  Smartphone,
  Sparkles,
  Star,
  Tablet,
  Trash2,
  UserCircle2,
  X,
} from 'lucide-react';
import {
  AiModeTask,
  AiPageContext,
  AiSource,
  AiTurn,
  BookmarkItem,
  BrowserSettings,
  BrowserTab,
  DownloadItem,
  HistoryItem,
  RenderedPage,
  SEARCH_ENGINES,
  SITE_PERMISSION_TYPES,
  ShortcutItem,
  SitePermissionItem,
  SitePermissionType,
  ThemeMode,
  UrlInspectionResult,
} from '../types';
import { extractHost, formatBytes, HOME_URL, isSafeHttpUrl, resolveAddress } from '../utils/url';
import { useAuth } from '../context/AuthContext';
import { useVoiceSearch } from '../hooks/useVoiceSearch';
import { AiModeView } from './AiModeView';
import { LiveWebView } from './LiveWebView';
import { OseiLogo } from './OseiLogo';
import type { AuthScreenMode } from './AuthModal';
import themeFluidBg from '../assets/images/osei_browser_theme_bg_1798862039196.jpg';
import themeForestBg from '../assets/images/osei_browser_theme_nature_1798862050615.jpg';
import themeSunsetBg from '../assets/images/osei_browser_theme_sunset_1798862060782.jpg';

const LEGACY_WALLPAPER_MAP: Record<string, string> = {
  '/src/assets/images/osei_browser_theme_bg_1798862039196.jpg': themeFluidBg,
  '/src/assets/images/osei_browser_theme_nature_1798862050615.jpg': themeForestBg,
  '/src/assets/images/osei_browser_theme_sunset_1798862060782.jpg': themeSunsetBg,
};

function resolveWallpaperUrl(raw?: string): string {
  if (!raw) return '';
  return LEGACY_WALLPAPER_MAP[raw] ?? raw;
}

type BrowserOverlay = 'none' | 'ai' | 'tabs' | 'bookmarks' | 'history' | 'downloads' | 'permissions' | 'settings';
type DeviceFrame = 'full' | 'tablet' | 'phone';

interface BrowserPreviewProps {
  settings: BrowserSettings;
  onUpdateSettings: (patch: Partial<BrowserSettings>) => void;
  onResetSettings: () => void;
  bookmarks: BookmarkItem[];
  onAddBookmark: (title: string, url: string, folder: string) => void;
  onUpdateBookmark: (id: string, title: string, url: string, folder: string) => void;
  onDeleteBookmark: (id: string) => void;
  history: HistoryItem[];
  onRecordHistory: (title: string, url: string, isIncognito: boolean) => void;
  onDeleteHistory: (id: string) => void;
  onClearHistory: () => void;
  shortcuts: ShortcutItem[];
  onAddShortcut: (title: string, url: string) => void;
  onDeleteShortcut: (id: string) => void;
  downloads: DownloadItem[];
  sitePermissions: SitePermissionItem[];
  onUpsertPermission: (host: string, type: SitePermissionType, allowed: boolean) => void;
  onDeletePermission: (id: string) => void;
  onClearPermissions: () => void;
  onStartZipDownload: () => void;
  onDeleteDownload: (id: string) => void;
  onClearDownloads: () => void;
  onClearBrowsingData: (opts: {
    history: boolean;
    bookmarks: boolean;
    downloads: boolean;
    permissions: boolean;
  }) => void;
  onOpenAccount?: () => void;
  onOpenAuth?: (mode: AuthScreenMode) => void;
}

function createTab(isIncognito = false, isDesktopMode = false, initialUrl = HOME_URL): BrowserTab {
  return {
    id: `${Date.now()}-${Math.random().toString(36).slice(2, 8)}`,
    url: initialUrl,
    title: initialUrl === HOME_URL ? 'New Tab' : extractHost(initialUrl) || 'New Tab',
    isIncognito,
    historyStack: [initialUrl],
    historyIndex: 0,
    isDesktopMode,
    lastAccessedAt: Date.now(),
  };
}

function extractPageContext(page: RenderedPage | undefined): AiPageContext | undefined {
  if (!page || page.kind === 'error') return undefined;
  const parts: string[] = [];
  if (page.description) parts.push(page.description);

  for (const block of page.blocks) {
    if (block.type === 'heading' || block.type === 'blockquote' || block.type === 'code') {
      parts.push(block.text);
    } else if (block.type === 'paragraph') {
      parts.push(block.inlines.map((n) => n.text).join(''));
    } else if (block.type === 'list') {
      for (const item of block.items) {
        parts.push(`- ${item.map((n) => n.text).join('')}`);
      }
    } else if (block.type === 'linkCard') {
      parts.push(block.description ? `${block.title}: ${block.description}` : block.title);
    }
    if (parts.join('\n').length > 12000) break;
  }

  if (page.searchResults.length > 0) {
    for (const r of page.searchResults.slice(0, 12)) {
      parts.push(`${r.title} (${r.host}): ${r.snippet}`);
    }
  }

  const text = parts.join('\n').trim().slice(0, 12000);
  if (!text) return undefined;
  return {
    title: page.title || page.host,
    url: page.finalUrl || page.requestedUrl,
    text,
  };
}

export function BrowserPreview({
  settings,
  onUpdateSettings,
  onResetSettings,
  bookmarks,
  onAddBookmark,
  onUpdateBookmark,
  onDeleteBookmark,
  history,
  onRecordHistory,
  onDeleteHistory,
  onClearHistory,
  shortcuts,
  onAddShortcut,
  onDeleteShortcut,
  downloads,
  sitePermissions,
  onUpsertPermission,
  onDeletePermission,
  onClearPermissions,
  onStartZipDownload,
  onDeleteDownload,
  onClearDownloads,
  onClearBrowsingData,
  onOpenAccount,
  onOpenAuth,
}: BrowserPreviewProps) {
  const { user, profile } = useAuth();
  const [tabs, setTabs] = useState<BrowserTab[]>(() => [createTab(false, settings.desktopSiteDefault)]);
  const [activeTabId, setActiveTabId] = useState<string>('');
  const [overlay, setOverlay] = useState<BrowserOverlay>('none');
  const [deviceFrame, setDeviceFrame] = useState<DeviceFrame>('full');
  const [addressInput, setAddressInput] = useState('');
  const [addressFocused, setAddressFocused] = useState(false);
  const [homeQuery, setHomeQuery] = useState('');
  const [notice, setNotice] = useState<string | null>(null);
  const [inspection, setInspection] = useState<Record<string, UrlInspectionResult>>({});
  const [inspectingUrl, setInspectingUrl] = useState(false);
  const [pages, setPages] = useState<Record<string, RenderedPage>>({});
  const [loadingPage, setLoadingPage] = useState(false);
  const [showSecurityPanel, setShowSecurityPanel] = useState(false);

  // Sub-screen states
  const [tabSection, setTabSection] = useState<'normal' | 'private'>('normal');
  const [historyFilter, setHistoryFilter] = useState('');
  const [confirmClearHistory, setConfirmClearHistory] = useState(false);
  const [bookmarkFolder, setBookmarkFolder] = useState('All');
  const [bmTitle, setBmTitle] = useState('');
  const [bmUrl, setBmUrl] = useState('https://');
  const [bmFolder, setBmFolder] = useState('General');
  const [editingBmId, setEditingBmId] = useState<string | null>(null);
  const [showAddShortcut, setShowAddShortcut] = useState(false);
  const [newScTitle, setNewScTitle] = useState('');
  const [newScUrl, setNewScUrl] = useState('https://');
  const [permHost, setPermHost] = useState('');
  const [permType, setPermType] = useState<SitePermissionType>('Location');
  const [permAllowed, setPermAllowed] = useState(false);
  const [permFilter, setPermFilter] = useState('');
  const [confirmResetSettings, setConfirmResetSettings] = useState(false);
  const [aiTurns, setAiTurns] = useState<AiTurn[]>([]);
  const [attachedAiPage, setAttachedAiPage] = useState<AiPageContext | null>(null);
  const [clearOpts, setClearOpts] = useState({
    history: true,
    bookmarks: false,
    downloads: false,
    permissions: false,
    cache: false,
  });
  const [menuOpen, setMenuOpen] = useState(false);
  const menuRef = useRef<HTMLDivElement>(null);
  const addressRef = useRef<HTMLInputElement>(null);
  const addressWrapRef = useRef<HTMLFormElement>(null);

  const activeTab = useMemo(
    () => tabs.find((t) => t.id === activeTabId) ?? tabs[0],
    [tabs, activeTabId]
  );

  useEffect(() => {
    if (!activeTabId && tabs[0]) {
      setActiveTabId(tabs[0].id);
    }
  }, [activeTabId, tabs]);

  useEffect(() => {
    if (!activeTab) return;
    if (!addressFocused) {
      setAddressInput(activeTab.url === HOME_URL ? '' : activeTab.url);
    }
    setShowSecurityPanel(false);
  }, [activeTab?.id, activeTab?.url, addressFocused]);

  useEffect(() => {
    const onDocClick = (e: MouseEvent) => {
      if (menuRef.current && !menuRef.current.contains(e.target as Node)) {
        setMenuOpen(false);
      }
      if (addressWrapRef.current && !addressWrapRef.current.contains(e.target as Node)) {
        setAddressFocused(false);
      }
    };
    document.addEventListener('mousedown', onDocClick);
    return () => document.removeEventListener('mousedown', onDocClick);
  }, []);

  // Desktop keyboard shortcuts
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      const mod = e.metaKey || e.ctrlKey;
      if (mod && e.key.toLowerCase() === 'l') {
        e.preventDefault();
        addressRef.current?.focus();
        addressRef.current?.select();
      } else if (mod && e.key.toLowerCase() === 't') {
        e.preventDefault();
        openNewTab(activeTab.isIncognito);
      } else if (mod && e.shiftKey && e.key.toLowerCase() === 'n') {
        e.preventDefault();
        openNewTab(true);
      } else if (mod && e.key.toLowerCase() === 'w') {
        e.preventDefault();
        closeTab(activeTab.id);
      } else if (e.key === 'Escape') {
        setMenuOpen(false);
        setShowSecurityPanel(false);
        setAddressFocused(false);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  });

  useEffect(() => {
    if (!notice) return;
    const timer = window.setTimeout(() => setNotice(null), 3400);
    return () => window.clearTimeout(timer);
  }, [notice]);

  const currentSearchEngine =
    SEARCH_ENGINES.find((e) => e.id === settings.searchEngine) ?? SEARCH_ENGINES[0];

  const isIncognito = activeTab.isIncognito;
  const isHome = activeTab.url === HOME_URL;
  const currentInspection = !isHome ? inspection[activeTab.url] : undefined;
  const currentPage = !isHome ? pages[activeTab.url] : undefined;
  const isBookmarked = !isHome && bookmarks.some((b) => b.url === activeTab.url);

  const normalTabCount = tabs.filter((t) => !t.isIncognito).length;
  const incognitoTabCount = tabs.filter((t) => t.isIncognito).length;

  const omniboxSuggestions = useMemo(() => {
    const q = addressInput.trim().toLowerCase();
    if (!addressFocused || q.length < 2) return [];
    const seen = new Set<string>();
    const results: { title: string; url: string; source: string }[] = [];
    for (const bm of bookmarks) {
      if (bm.title.toLowerCase().includes(q) || bm.url.toLowerCase().includes(q)) {
        if (!seen.has(bm.url)) {
          seen.add(bm.url);
          results.push({ title: bm.title, url: bm.url, source: 'Bookmark' });
        }
      }
      if (results.length >= 4) return results;
    }
    for (const h of history) {
      if (h.title.toLowerCase().includes(q) || h.url.toLowerCase().includes(q)) {
        if (!seen.has(h.url)) {
          seen.add(h.url);
          results.push({ title: h.title, url: h.url, source: 'History' });
        }
      }
      if (results.length >= 6) return results;
    }
    for (const sc of shortcuts) {
      if (sc.title.toLowerCase().includes(q) || sc.url.toLowerCase().includes(q)) {
        if (!seen.has(sc.url)) {
          seen.add(sc.url);
          results.push({ title: sc.title, url: sc.url, source: 'Shortcut' });
        }
      }
      if (results.length >= 6) return results;
    }
    return results;
  }, [addressInput, addressFocused, bookmarks, history, shortcuts]);

  const inspectUrl = async (targetUrl: string) => {
    if (!isSafeHttpUrl(targetUrl)) return;
    setInspectingUrl(true);
    try {
      const res = await fetch(`/api/inspect-url?url=${encodeURIComponent(targetUrl)}`);
      if (!res.ok) {
        const body = (await res.json().catch(() => ({}))) as { error?: string };
        setInspection((prev) => ({
          ...prev,
          [targetUrl]: {
            url: targetUrl,
            host: extractHost(targetUrl),
            isHttps: targetUrl.startsWith('https://'),
            reachable: false,
            status: null,
            redirectLocation: null,
            hstsEnabled: false,
            contentType: null,
            error: body.error ?? 'Connection check was blocked by server policy.',
          },
        }));
        return;
      }
      const data = (await res.json()) as UrlInspectionResult;
      setInspection((prev) => ({ ...prev, [targetUrl]: data }));
    } catch {
      setInspection((prev) => ({
        ...prev,
        [targetUrl]: {
          url: targetUrl,
          host: extractHost(targetUrl),
          isHttps: targetUrl.startsWith('https://'),
          reachable: false,
          status: null,
          redirectLocation: null,
          hstsEnabled: false,
          contentType: null,
          error: 'Network error while checking this website.',
        },
      }));
    } finally {
      setInspectingUrl(false);
    }
  };

  const fetchLivePage = async (targetUrl: string, tabId: string, desktopMode: boolean) => {
    if (!isSafeHttpUrl(targetUrl)) return;
    setLoadingPage(true);
    try {
      const res = await fetch(
        `/api/fetch-page?url=${encodeURIComponent(targetUrl)}&desktop=${desktopMode ? '1' : '0'}`
      );
      if (!res.ok) {
        const body = (await res.json().catch(() => ({}))) as { error?: string };
        setPages((prev) => ({
          ...prev,
          [targetUrl]: {
            kind: 'error',
            requestedUrl: targetUrl,
            finalUrl: targetUrl,
            host: extractHost(targetUrl),
            isHttps: targetUrl.startsWith('https://'),
            status: res.status,
            title: extractHost(targetUrl) || 'Load failed',
            navLinks: [],
            blocks: [],
            searchResults: [],
            error: body.error ?? 'Could not load this website right now.',
          },
        }));
        return;
      }
      const data = (await res.json()) as RenderedPage;
      setPages((prev) => ({ ...prev, [targetUrl]: data }));
      if (data.title) {
        setTabs((prev) =>
          prev.map((tab) =>
            tab.id === tabId && tab.url === targetUrl ? { ...tab, title: data.title } : tab
          )
        );
      }
    } catch {
      setPages((prev) => ({
        ...prev,
        [targetUrl]: {
          kind: 'error',
          requestedUrl: targetUrl,
          finalUrl: targetUrl,
          host: extractHost(targetUrl),
          isHttps: targetUrl.startsWith('https://'),
          status: null,
          title: extractHost(targetUrl) || 'Network error',
          navLinks: [],
          blocks: [],
          searchResults: [],
          error: 'Network error while loading this website.',
        },
      }));
    } finally {
      setLoadingPage(false);
    }
  };

  const navigateActiveTab = (rawInput: string) => {
    setAddressFocused(false);
    addressRef.current?.blur();
    const resolved = resolveAddress(rawInput, settings.searchEngine);
    if (resolved.kind === 'blocked' || resolved.kind === 'invalid') {
      setNotice(resolved.reason);
      return;
    }
    let targetUrl = resolved.url;
    if (resolved.kind === 'url' && settings.httpsUpgradeEnabled && targetUrl.startsWith('http://')) {
      targetUrl = 'https://' + targetUrl.slice('http://'.length);
    }
    const label = resolved.kind === 'search' ? resolved.query : resolved.host;
    const normalizedDestHost =
      resolved.kind === 'url' ? resolved.host.trim().toLowerCase().replace(/^www\./, '') : '';
    const hostDesktopRule = normalizedDestHost
      ? sitePermissions.find((p) => p.host === normalizedDestHost && p.type === 'Desktop site')
      : undefined;
    const effectiveDesktop = hostDesktopRule ? hostDesktopRule.allowed : activeTab.isDesktopMode;
    setTabs((prev) =>
      prev.map((tab) => {
        if (tab.id !== activeTab.id) return tab;
        const nextStack = tab.historyStack.slice(0, tab.historyIndex + 1);
        nextStack.push(targetUrl);
        return {
          ...tab,
          url: targetUrl,
          title: label,
          isDesktopMode: effectiveDesktop,
          historyStack: nextStack,
          historyIndex: nextStack.length - 1,
          lastAccessedAt: Date.now(),
        };
      })
    );
    setOverlay('none');
    if (settings.saveHistory) {
      onRecordHistory(label, targetUrl, activeTab.isIncognito);
    }
    void inspectUrl(targetUrl);
    void fetchLivePage(targetUrl, activeTab.id, effectiveDesktop);
  };

  const getDefaultPermissionAllowed = (type: SitePermissionType): boolean => {
    switch (type) {
      case 'JavaScript':
        return settings.javascriptEnabled;
      case 'Cookies':
        return settings.cookiesEnabled;
      case 'Pop-ups':
        return !settings.blockPopups;
      case 'Autoplay':
        return settings.autoplayMedia;
      case 'Desktop site':
        return settings.desktopSiteDefault;
      case 'Location':
      case 'Camera':
      case 'Microphone':
      case 'Notifications':
        return false;
    }
  };

  const getEffectivePermission = (host: string, type: SitePermissionType) => {
    const normalized = host.trim().toLowerCase().replace(/^www\./, '');
    const saved = sitePermissions.find((p) => p.host === normalized && p.type === type);
    return {
      allowed: saved ? saved.allowed : getDefaultPermissionAllowed(type),
      isCustom: Boolean(saved),
    };
  };

  const toggleDesktopSite = () => {
    const nextMode = !activeTab.isDesktopMode;
    setTabs((prev) =>
      prev.map((tab) => (tab.id === activeTab.id ? { ...tab, isDesktopMode: nextMode } : tab))
    );
    if (!isHome && !activeTab.isIncognito) {
      const host = extractHost(activeTab.url).trim().toLowerCase().replace(/^www\./, '');
      if (host) {
        onUpsertPermission(host, 'Desktop site', nextMode);
      }
    }
    setNotice(nextMode ? 'Desktop site enabled for this tab.' : 'Mobile site view enabled for this tab.');
    if (!isHome) {
      void fetchLivePage(activeTab.url, activeTab.id, nextMode);
    }
  };

  const openPermissionsOverlay = () => {
    if (!isHome && !permHost) {
      setPermHost(extractHost(activeTab.url).replace(/^www\./, ''));
    }
    setOverlay(overlay === 'permissions' ? 'none' : 'permissions');
    setMenuOpen(false);
    setShowSecurityPanel(false);
  };

  const askAiMode = async (
    rawQuestion: string,
    mode: AiModeTask = 'chat',
    explicitPageContext?: AiPageContext
  ) => {
    const question = rawQuestion.trim();
    if (!question) return;
    setOverlay('ai');
    setMenuOpen(false);
    setShowSecurityPanel(false);

    const contextToSend = explicitPageContext ?? attachedAiPage ?? undefined;
    if (explicitPageContext) {
      setAttachedAiPage(explicitPageContext);
    }

    const turnId = `ai-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`;
    const priorHistory = aiTurns
      .filter((t) => !t.loading && !t.error && t.answer)
      .slice(-6)
      .map((t) => ({ question: t.question, answer: t.answer }));

    setAiTurns((prev) => [
      ...prev,
      { id: turnId, question, sources: [], loading: true, mode },
    ]);

    try {
      const res = await fetch('/api/ai-search', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          query: question,
          mode,
          history: priorHistory,
          ...(contextToSend ? { pageContext: contextToSend } : {}),
        }),
      });
      const body = (await res.json().catch(() => ({}))) as {
        answer?: string;
        sources?: AiSource[];
        model?: string;
        error?: string;
      };
      if (!res.ok || !body.answer) {
        throw new Error(body.error || 'AI Mode could not answer this question right now.');
      }
      setAiTurns((prev) =>
        prev.map((t) =>
          t.id === turnId
            ? {
                ...t,
                answer: body.answer,
                sources: body.sources ?? [],
                model: body.model,
                loading: false,
              }
            : t
        )
      );
    } catch (err) {
      setAiTurns((prev) =>
        prev.map((t) =>
          t.id === turnId
            ? {
                ...t,
                loading: false,
                error: err instanceof Error ? err.message : 'AI Mode request failed.',
              }
            : t
        )
      );
    }
  };

  const summarizeActivePage = () => {
    const context = extractPageContext(currentPage);
    if (!context) {
      setNotice('Load a readable webpage first to summarize it with AI Mode.');
      return;
    }
    void askAiMode(`Summarize this page: ${context.title}`, 'summarize', context);
  };

  const voice = useVoiceSearch((spokenText) => {
    if (overlay === 'ai') {
      void askAiMode(spokenText);
    } else {
      navigateActiveTab(spokenText);
    }
  });

  const goHistoryStep = (delta: -1 | 1) => {
    const nextIdx = activeTab.historyIndex + delta;
    if (nextIdx < 0 || nextIdx >= activeTab.historyStack.length) return;
    const targetUrl = activeTab.historyStack[nextIdx];
    setTabs((prev) =>
      prev.map((tab) =>
        tab.id === activeTab.id
          ? {
              ...tab,
              url: targetUrl,
              title: targetUrl === HOME_URL ? 'New Tab' : pages[targetUrl]?.title || extractHost(targetUrl) || targetUrl,
              historyIndex: nextIdx,
            }
          : tab
      )
    );
    if (targetUrl !== HOME_URL) {
      if (!inspection[targetUrl]) void inspectUrl(targetUrl);
      if (!pages[targetUrl]) void fetchLivePage(targetUrl, activeTab.id, activeTab.isDesktopMode);
    }
  };

  const goHome = () => {
    setOverlay('none');
    const homeTarget = settings.homepageUrl && settings.homepageUrl !== HOME_URL
      ? settings.homepageUrl
      : HOME_URL;
    if (homeTarget !== HOME_URL) {
      navigateActiveTab(homeTarget);
      return;
    }
    setTabs((prev) =>
      prev.map((tab) => {
        if (tab.id !== activeTab.id) return tab;
        const nextStack = tab.historyStack.slice(0, tab.historyIndex + 1);
        nextStack.push(HOME_URL);
        return {
          ...tab,
          url: HOME_URL,
          title: 'New Tab',
          historyStack: nextStack,
          historyIndex: nextStack.length - 1,
        };
      })
    );
  };

  const openNewTab = (incognito: boolean) => {
    const fresh = createTab(incognito, settings.desktopSiteDefault);
    setTabs((prev) => [...prev, fresh]);
    setActiveTabId(fresh.id);
    setTabSection(incognito ? 'private' : 'normal');
    setOverlay('none');
    setMenuOpen(false);
  };

  const closeTab = (tabId: string) => {
    const target = tabs.find((t) => t.id === tabId);
    if (!target) return;
    const remaining = tabs.filter((t) => t.id !== tabId);
    const closedLastIncognito = target.isIncognito && !remaining.some((t) => t.isIncognito);

    if (remaining.length === 0) {
      const fresh = createTab(false, settings.desktopSiteDefault);
      setTabs([fresh]);
      setActiveTabId(fresh.id);
    } else {
      setTabs(remaining);
      if (activeTab.id === tabId) {
        const next = remaining.reduce((a, b) => (b.lastAccessedAt > a.lastAccessedAt ? b : a));
        setActiveTabId(next.id);
      }
    }
    if (closedLastIncognito) {
      setNotice('All private tabs closed. Local private tab state cleared.');
    }
  };

  const closeAllTabs = (incognitoOnly: boolean) => {
    const hadIncognito = tabs.some((t) => t.isIncognito);
    const remaining = incognitoOnly ? tabs.filter((t) => !t.isIncognito) : [];
    if (remaining.length === 0) {
      const fresh = createTab(false, settings.desktopSiteDefault);
      setTabs([fresh]);
      setActiveTabId(fresh.id);
    } else {
      setTabs(remaining);
      if (!remaining.some((t) => t.id === activeTab.id)) {
        setActiveTabId(remaining[remaining.length - 1].id);
      }
    }
    if (hadIncognito) {
      setNotice('Private tabs closed and cleared.');
    }
  };

  const copyCurrentUrl = async () => {
    setMenuOpen(false);
    if (isHome) return;
    try {
      await navigator.clipboard.writeText(activeTab.url);
      setNotice('Link copied to clipboard.');
    } catch {
      setNotice('Could not copy link in this browser.');
    }
  };

  const shareCurrentPage = async () => {
    setMenuOpen(false);
    if (isHome) return;
    if (navigator.share) {
      try {
        await navigator.share({ title: activeTab.title, url: activeTab.url });
        return;
      } catch {
        // Fallback to copy
      }
    }
    await copyCurrentUrl();
  };

  const toggleBookmarkCurrent = () => {
    if (isHome) return;
    if (activeTab.isIncognito) {
      setNotice('Bookmarks cannot be saved directly from Private tabs.');
      return;
    }
    const existing = bookmarks.find((b) => b.url === activeTab.url);
    if (existing) {
      onDeleteBookmark(existing.id);
      setNotice('Removed from bookmarks.');
    } else {
      onAddBookmark(activeTab.title || extractHost(activeTab.url), activeTab.url, 'General');
      setNotice('Saved to bookmarks.');
    }
  };

  const handleBookmarkFormSubmit = (e: FormEvent) => {
    e.preventDefault();
    const resolved = resolveAddress(bmUrl, settings.searchEngine);
    if (resolved.kind !== 'url') {
      setNotice('Please enter a valid https:// or http:// URL.');
      return;
    }
    const cleanTitle = bmTitle.trim() || resolved.host;
    const cleanFolder = bmFolder.trim() || 'General';
    if (editingBmId) {
      onUpdateBookmark(editingBmId, cleanTitle, resolved.url, cleanFolder);
      setEditingBmId(null);
      setNotice('Bookmark updated.');
    } else {
      onAddBookmark(cleanTitle, resolved.url, cleanFolder);
      setNotice('Bookmark saved.');
    }
    setBmTitle('');
    setBmUrl('https://');
    setBmFolder('General');
  };

  const handleShortcutSubmit = (e: FormEvent) => {
    e.preventDefault();
    const resolved = resolveAddress(newScUrl, settings.searchEngine);
    if (resolved.kind !== 'url') {
      setNotice('Enter a valid website address for the shortcut.');
      return;
    }
    onAddShortcut(newScTitle.trim() || resolved.host, resolved.url);
    setNewScTitle('');
    setNewScUrl('https://');
    setShowAddShortcut(false);
  };

  const handlePermissionSubmit = (e: FormEvent) => {
    e.preventDefault();
    const cleaned = permHost.trim();
    if (!cleaned) {
      setNotice('Enter a domain name such as wikipedia.org.');
      return;
    }
    onUpsertPermission(cleaned, permType, permAllowed);
    setPermHost('');
    setNotice('Site permission rule saved.');
  };

  const folders = useMemo(
    () => ['All', ...Array.from(new Set(bookmarks.map((b) => b.folder))).sort()],
    [bookmarks]
  );
  const filteredBookmarks =
    bookmarkFolder === 'All' ? bookmarks : bookmarks.filter((b) => b.folder === bookmarkFolder);

  const filteredHistory = useMemo(() => {
    const q = historyFilter.trim().toLowerCase();
    if (!q) return history;
    return history.filter(
      (h) => h.title.toLowerCase().includes(q) || h.url.toLowerCase().includes(q)
    );
  }, [history, historyFilter]);

  const frameClass =
    deviceFrame === 'phone'
      ? 'max-w-[412px] mx-auto rounded-[28px] border-[6px] border-slate-800 dark:border-slate-700 shadow-xl'
      : deviceFrame === 'tablet'
        ? 'max-w-[820px] mx-auto rounded-2xl border border-slate-300 dark:border-slate-700 shadow-lg'
        : 'w-full rounded-xl border border-slate-200 dark:border-slate-800';

  const shellSurface = isIncognito
    ? 'bg-slate-950 text-slate-100 border-slate-800'
    : 'bg-white dark:bg-slate-900 text-slate-900 dark:text-slate-100';

  const barSurface = isIncognito
    ? 'bg-slate-900 border-slate-800'
    : 'bg-slate-50 dark:bg-slate-950/70 border-slate-200 dark:border-slate-800';

  const subtleText = isIncognito
    ? 'text-slate-400'
    : 'text-slate-500 dark:text-slate-400';

  return (
    <div className="mx-auto max-w-[1400px] px-4 sm:px-6 py-5 space-y-4">
      {/* Workspace Toolbar */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-1 p-1 rounded-lg bg-slate-100 dark:bg-slate-800">
          {(
            [
              { id: 'full', label: 'Full Width', icon: Monitor },
              { id: 'tablet', label: 'Tablet', icon: Tablet },
              { id: 'phone', label: 'Phone', icon: Smartphone },
            ] as const
          ).map(({ id, label, icon: Icon }) => (
            <button
              key={id}
              type="button"
              onClick={() => setDeviceFrame(id)}
              className={`inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium rounded-md transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
                deviceFrame === id
                  ? 'bg-white dark:bg-slate-950 text-slate-900 dark:text-slate-100 shadow-xs'
                  : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-100'
              }`}
            >
              <Icon className="w-3.5 h-3.5" />
              <span>{label}</span>
            </button>
          ))}
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={() => setOverlay(overlay === 'ai' ? 'none' : 'ai')}
            className={`inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium rounded-lg border transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
              overlay === 'ai'
                ? 'border-blue-600 bg-blue-700 text-white'
                : 'border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-700 dark:text-slate-200 hover:bg-slate-50 dark:hover:bg-slate-800'
            }`}
          >
            <Sparkles className="w-3.5 h-3.5" />
            <span>AI Mode</span>
          </button>
          <button
            type="button"
            onClick={toggleDesktopSite}
            className={`inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium rounded-lg border transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
              activeTab.isDesktopMode
                ? 'border-blue-600 bg-blue-50 dark:bg-blue-950/60 text-blue-700 dark:text-blue-300'
                : 'border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-700 dark:text-slate-200 hover:bg-slate-50 dark:hover:bg-slate-800'
            }`}
          >
            <Monitor className="w-3.5 h-3.5" />
            <span>{activeTab.isDesktopMode ? 'Desktop Site: On' : 'Desktop Site'}</span>
          </button>
          <button
            type="button"
            onClick={openPermissionsOverlay}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-700 dark:text-slate-200 hover:bg-slate-50 dark:hover:bg-slate-800 transition-colors whitespace-nowrap shrink-0 cursor-pointer"
          >
            <SlidersHorizontal className="w-3.5 h-3.5" />
            <span>Site Controls</span>
          </button>
          <button
            type="button"
            onClick={() => openNewTab(true)}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-700 dark:text-slate-200 hover:bg-slate-50 dark:hover:bg-slate-800 transition-colors whitespace-nowrap shrink-0 cursor-pointer"
          >
            <EyeOff className="w-3.5 h-3.5" />
            <span>New Private Tab</span>
          </button>
          <button
            type="button"
            onClick={() => setOverlay(overlay === 'settings' ? 'none' : 'settings')}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-700 dark:text-slate-200 hover:bg-slate-50 dark:hover:bg-slate-800 transition-colors whitespace-nowrap shrink-0 cursor-pointer"
          >
            <Settings className="w-3.5 h-3.5" />
            <span>Settings</span>
          </button>
        </div>
      </div>

      {/* Browser Shell Frame */}
      <div className={`${frameClass} ${shellSurface} overflow-hidden flex flex-col min-h-[700px] transition-colors`}>
        {/* Desktop/Tablet Tab Strip */}
        {deviceFrame !== 'phone' && (
          <div className={`hidden sm:flex items-center gap-1 px-3 pt-2 border-b ${barSurface} overflow-x-auto`}>
            {tabs.map((tab) => {
              const isActive = tab.id === activeTab.id;
              return (
                <div
                  key={tab.id}
                  className={`group flex items-center gap-2 px-3 py-2 text-xs rounded-t-lg border border-b-0 max-w-[210px] min-w-[110px] transition-colors cursor-pointer ${
                    isActive
                      ? isIncognito
                        ? 'bg-slate-950 text-slate-100 border-slate-800'
                        : 'bg-white dark:bg-slate-900 text-slate-900 dark:text-slate-100 border-slate-200 dark:border-slate-800'
                      : isIncognito
                        ? 'bg-transparent text-slate-400 border-transparent hover:bg-slate-800/60'
                        : 'bg-transparent text-slate-600 dark:text-slate-400 border-transparent hover:bg-slate-200/60 dark:hover:bg-slate-800/60'
                  }`}
                  onClick={() => {
                    setActiveTabId(tab.id);
                    setOverlay('none');
                  }}
                >
                  {tab.isIncognito && <EyeOff className="w-3 h-3 shrink-0 text-blue-400" />}
                  <span className="truncate flex-1 font-medium">{tab.title}</span>
                  <button
                    type="button"
                    aria-label={`Close ${tab.title}`}
                    onClick={(e) => {
                      e.stopPropagation();
                      closeTab(tab.id);
                    }}
                    className="p-0.5 rounded hover:bg-slate-300/50 dark:hover:bg-slate-700 cursor-pointer"
                  >
                    <X className="w-3 h-3" />
                  </button>
                </div>
              );
            })}
            <button
              type="button"
              onClick={() => openNewTab(isIncognito)}
              aria-label="Open new tab"
              className="p-1.5 mb-1 rounded-md hover:bg-slate-200 dark:hover:bg-slate-800 shrink-0 cursor-pointer"
            >
              <Plus className="w-4 h-4" />
            </button>
          </div>
        )}

        {/* Omnibox / Address Bar */}
        <div className={`px-3 py-2.5 border-b ${barSurface} flex items-center gap-2 relative`}>
          <div className="hidden sm:flex items-center gap-0.5 shrink-0">
            <button
              type="button"
              onClick={() => goHistoryStep(-1)}
              disabled={activeTab.historyIndex <= 0}
              aria-label="Back"
              className="p-2 rounded-lg hover:bg-slate-200/70 dark:hover:bg-slate-800 disabled:opacity-35 cursor-pointer"
            >
              <ArrowLeft className="w-4 h-4" />
            </button>
            <button
              type="button"
              onClick={() => goHistoryStep(1)}
              disabled={activeTab.historyIndex >= activeTab.historyStack.length - 1}
              aria-label="Forward"
              className="p-2 rounded-lg hover:bg-slate-200/70 dark:hover:bg-slate-800 disabled:opacity-35 cursor-pointer"
            >
              <ArrowRight className="w-4 h-4" />
            </button>
            <button
              type="button"
              onClick={() => {
                if (!isHome) {
                  void inspectUrl(activeTab.url);
                  void fetchLivePage(activeTab.url, activeTab.id, activeTab.isDesktopMode);
                }
              }}
              aria-label="Refresh"
              className="p-2 rounded-lg hover:bg-slate-200/70 dark:hover:bg-slate-800 cursor-pointer"
            >
              <RefreshCw className={`w-4 h-4 ${inspectingUrl || loadingPage ? 'animate-spin' : ''}`} />
            </button>
          </div>

          <form
            ref={addressWrapRef}
            onSubmit={(e) => {
              e.preventDefault();
              navigateActiveTab(addressInput);
            }}
            className="flex-1 min-w-0 relative"
          >
            <div
              className={`flex items-center gap-2 h-10 px-3.5 rounded-full border transition-colors ${
                isIncognito
                  ? 'bg-slate-800/90 border-slate-700 focus-within:border-blue-400'
                  : 'bg-white dark:bg-slate-900 border-slate-300 dark:border-slate-700 focus-within:border-blue-600'
              }`}
            >
              <button
                type="button"
                onClick={() => setShowSecurityPanel((v) => !v)}
                aria-label="Connection details"
                className="shrink-0 cursor-pointer"
              >
                {isHome ? (
                  isIncognito ? (
                    <EyeOff className="w-4 h-4 text-blue-400" />
                  ) : (
                    <Search className={`w-4 h-4 ${subtleText}`} />
                  )
                ) : activeTab.url.startsWith('https://') ? (
                  <Lock className="w-4 h-4 text-blue-600 dark:text-blue-400" />
                ) : (
                  <LockOpen className="w-4 h-4 text-red-600 dark:text-red-400" />
                )}
              </button>
              <input
                ref={addressRef}
                type="text"
                value={addressInput}
                onFocus={() => setAddressFocused(true)}
                onChange={(e) => setAddressInput(e.target.value)}
                placeholder={
                  isIncognito
                    ? 'Search privately or type URL'
                    : `Search ${currentSearchEngine.name} or type URL`
                }
                className="w-full min-w-0 bg-transparent text-sm focus:outline-none placeholder:text-slate-400"
              />
              {addressFocused && addressInput && (
                <button
                  type="button"
                  onClick={() => setAddressInput('')}
                  aria-label="Clear address"
                  className="shrink-0 cursor-pointer p-1 rounded-full hover:bg-slate-100 dark:hover:bg-slate-800"
                >
                  <X className="w-3.5 h-3.5" />
                </button>
              )}
              <button
                type="button"
                onClick={voice.start}
                aria-label="Voice search"
                title="Voice search"
                className={`shrink-0 cursor-pointer p-1.5 rounded-full transition-colors ${
                  voice.listening
                    ? 'bg-red-600 text-white'
                    : 'hover:bg-slate-100 dark:hover:bg-slate-800 text-slate-600 dark:text-slate-300'
                }`}
              >
                <Mic className="w-3.5 h-3.5" />
              </button>
              <button
                type="button"
                onClick={() => {
                  const q = addressInput.trim();
                  if (q && q !== activeTab.url) {
                    void askAiMode(q);
                  } else {
                    setOverlay(overlay === 'ai' ? 'none' : 'ai');
                  }
                }}
                aria-label="AI Mode"
                title="Ask AI Mode"
                className={`shrink-0 cursor-pointer p-1.5 rounded-full transition-colors ${
                  overlay === 'ai'
                    ? 'bg-blue-700 text-white'
                    : 'hover:bg-blue-50 dark:hover:bg-slate-800 text-blue-700 dark:text-blue-400'
                }`}
              >
                <Sparkles className="w-3.5 h-3.5" />
              </button>
              {!isHome && !addressFocused && (
                <button
                  type="button"
                  onClick={toggleBookmarkCurrent}
                  aria-label="Toggle bookmark"
                  className="shrink-0 cursor-pointer p-1 rounded-full hover:bg-slate-100 dark:hover:bg-slate-800"
                >
                  {isBookmarked ? (
                    <BookmarkCheck className="w-4 h-4 text-blue-600 dark:text-blue-400" />
                  ) : (
                    <Star className={`w-4 h-4 ${subtleText}`} />
                  )}
                </button>
              )}
            </div>

            {omniboxSuggestions.length > 0 && (
              <div
                className={`absolute left-0 right-0 top-11 z-40 rounded-xl border shadow-lg overflow-hidden ${
                  isIncognito
                    ? 'bg-slate-900 border-slate-700 text-slate-100'
                    : 'bg-white dark:bg-slate-900 border-slate-200 dark:border-slate-700 text-slate-900 dark:text-slate-100'
                }`}
              >
                {omniboxSuggestions.map((s) => (
                  <button
                    key={`${s.source}-${s.url}`}
                    type="button"
                    onMouseDown={(e) => {
                      e.preventDefault();
                      navigateActiveTab(s.url);
                    }}
                    className="w-full px-4 py-2.5 text-left flex items-center justify-between gap-3 hover:bg-slate-100 dark:hover:bg-slate-800 transition-colors cursor-pointer"
                  >
                    <div className="min-w-0">
                      <div className="text-sm font-medium truncate">{s.title}</div>
                      <div className={`text-xs font-mono truncate ${subtleText}`}>{s.url}</div>
                    </div>
                    <span className={`text-xs shrink-0 ${subtleText}`}>{s.source}</span>
                  </button>
                ))}
              </div>
            )}
          </form>

          <div className="flex items-center gap-1 shrink-0" ref={menuRef}>
            <button
              type="button"
              onClick={() => setOverlay(overlay === 'tabs' ? 'none' : 'tabs')}
              aria-label="View open tabs"
              className={`w-8 h-8 rounded-md border text-xs font-semibold tabular-nums flex items-center justify-center transition-colors cursor-pointer ${
                isIncognito
                  ? 'border-slate-500 text-slate-100 hover:bg-slate-800'
                  : 'border-slate-400 dark:border-slate-500 text-slate-800 dark:text-slate-100 hover:bg-slate-200 dark:hover:bg-slate-800'
              }`}
            >
              {tabs.length}
            </button>
            <button
              type="button"
              onClick={() => setMenuOpen((o) => !o)}
              aria-label="Browser menu"
              className="px-2.5 h-8 rounded-md text-xs font-medium hover:bg-slate-200/80 dark:hover:bg-slate-800 cursor-pointer"
            >
              Menu
            </button>

            {menuOpen && (
              <div
                className={`absolute right-3 top-13 z-40 w-60 rounded-xl border shadow-lg py-1.5 text-sm ${
                  isIncognito
                    ? 'bg-slate-900 border-slate-700 text-slate-100'
                    : 'bg-white dark:bg-slate-900 border-slate-200 dark:border-slate-700 text-slate-800 dark:text-slate-100'
                }`}
              >
                <MenuButton onClick={() => openNewTab(false)} icon={Plus} label="New Tab" />
                <MenuButton onClick={() => openNewTab(true)} icon={EyeOff} label="New Private Tab" />
                {!isHome && (
                  <>
                    <div className="my-1 border-t border-slate-200 dark:border-slate-800" />
                    {currentPage && currentPage.kind !== 'error' && (
                      <MenuButton
                        onClick={summarizeActivePage}
                        icon={Sparkles}
                        label="Summarize Page (AI)"
                      />
                    )}
                    <MenuButton onClick={copyCurrentUrl} icon={Copy} label="Copy Link" />
                    <MenuButton onClick={shareCurrentPage} icon={Share2} label="Share Page" />
                    <MenuButton
                      onClick={() => {
                        setMenuOpen(false);
                        window.print();
                      }}
                      icon={Printer}
                      label="Print Page"
                    />
                  </>
                )}
                <div className="my-1 border-t border-slate-200 dark:border-slate-800" />
                <MenuButton
                  onClick={() => {
                    setOverlay('bookmarks');
                    setMenuOpen(false);
                  }}
                  icon={Bookmark}
                  label="Bookmarks"
                  count={bookmarks.length}
                />
                <MenuButton
                  onClick={() => {
                    setOverlay('history');
                    setMenuOpen(false);
                  }}
                  icon={History}
                  label="History"
                  count={history.length}
                />
                <MenuButton
                  onClick={() => {
                    setOverlay('downloads');
                    setMenuOpen(false);
                  }}
                  icon={Download}
                  label="Downloads"
                  count={downloads.length}
                />
                <button
                  type="button"
                  onClick={() => {
                    toggleDesktopSite();
                    setMenuOpen(false);
                  }}
                  className="w-full px-3.5 py-2 flex items-center justify-between gap-2 hover:bg-slate-100 dark:hover:bg-slate-800 transition-colors cursor-pointer"
                >
                  <span className="flex items-center gap-2.5">
                    <Monitor className="w-4 h-4 opacity-70" />
                    <span>Desktop site</span>
                  </span>
                  <span
                    className={`w-4 h-4 rounded border flex items-center justify-center ${
                      activeTab.isDesktopMode
                        ? 'bg-blue-700 border-blue-700 text-white'
                        : 'border-slate-400 dark:border-slate-600'
                    }`}
                  >
                    {activeTab.isDesktopMode && <Check className="w-3 h-3" />}
                  </span>
                </button>
                <MenuButton
                  onClick={openPermissionsOverlay}
                  icon={SlidersHorizontal}
                  label="Site Controls"
                  count={sitePermissions.length}
                />
                <div className="my-1 border-t border-slate-200 dark:border-slate-800" />
                {onOpenAccount && (
                  <MenuButton
                    onClick={() => {
                      setMenuOpen(false);
                      if (user) {
                        onOpenAccount();
                      } else if (onOpenAuth) {
                        onOpenAuth('signin');
                      } else {
                        onOpenAccount();
                      }
                    }}
                    icon={UserCircle2}
                    label={
                      user
                        ? profile?.displayName || user.displayName || 'Account'
                        : 'Sign in / Create Account'
                    }
                  />
                )}
                <MenuButton
                  onClick={() => {
                    setOverlay('settings');
                    setMenuOpen(false);
                  }}
                  icon={Settings}
                  label="Settings"
                />
              </div>
            )}
          </div>

          {showSecurityPanel && (
            <div
              className={`absolute left-4 top-13 z-40 w-[min(390px,calc(100%-2rem))] max-h-[75vh] overflow-y-auto rounded-xl border shadow-lg p-4 text-sm space-y-3 ${
                isIncognito
                  ? 'bg-slate-900 border-slate-700 text-slate-100'
                  : 'bg-white dark:bg-slate-900 border-slate-200 dark:border-slate-700 text-slate-800 dark:text-slate-100'
              }`}
            >
              <div className="flex items-center justify-between gap-2">
                <div className="min-w-0">
                  <div className="font-semibold truncate">
                    {isHome
                      ? 'Internal home screen'
                      : activeTab.url.startsWith('https://')
                        ? 'Connection is HTTPS'
                        : 'Connection is HTTP (unencrypted)'}
                  </div>
                  {!isHome && (
                    <div className={`text-xs font-mono truncate ${subtleText}`}>
                      {extractHost(activeTab.url)}
                    </div>
                  )}
                </div>
                <button
                  type="button"
                  onClick={() => setShowSecurityPanel(false)}
                  className="p-1 rounded hover:bg-slate-100 dark:hover:bg-slate-800 cursor-pointer shrink-0"
                >
                  <X className="w-3.5 h-3.5" />
                </button>
              </div>

              {!isHome && (
                <>
                  <div className="flex items-center justify-between gap-3 py-2 border-t border-slate-200 dark:border-slate-800">
                    <div>
                      <div className="text-xs font-medium">Desktop site</div>
                      <div className={`text-[11px] ${subtleText}`}>Request desktop layout &amp; User-Agent</div>
                    </div>
                    <button
                      type="button"
                      role="switch"
                      aria-checked={activeTab.isDesktopMode}
                      onClick={toggleDesktopSite}
                      className={`relative w-10 h-6 rounded-full transition-colors shrink-0 cursor-pointer ${
                        activeTab.isDesktopMode ? 'bg-blue-700' : 'bg-slate-300 dark:bg-slate-700'
                      }`}
                    >
                      <span
                        className={`absolute top-1 left-1 w-4 h-4 rounded-full bg-white transition-transform ${
                          activeTab.isDesktopMode ? 'translate-x-4' : 'translate-x-0'
                        }`}
                      />
                    </button>
                  </div>

                  <div className="flex items-center justify-between gap-3 py-2 border-t border-slate-200 dark:border-slate-800">
                    <span className="text-xs font-medium">Text size</span>
                    <div className="flex items-center gap-1.5">
                      <button
                        type="button"
                        onClick={() => onUpdateSettings({ textSizePercent: Math.max(80, settings.textSizePercent - 5) })}
                        className="w-7 h-7 rounded border border-slate-300 dark:border-slate-700 text-xs font-semibold hover:bg-slate-100 dark:hover:bg-slate-800 cursor-pointer"
                      >
                        −
                      </button>
                      <span className="w-11 text-center text-xs tabular-nums font-medium">
                        {settings.textSizePercent}%
                      </span>
                      <button
                        type="button"
                        onClick={() => onUpdateSettings({ textSizePercent: Math.min(150, settings.textSizePercent + 5) })}
                        className="w-7 h-7 rounded border border-slate-300 dark:border-slate-700 text-xs font-semibold hover:bg-slate-100 dark:hover:bg-slate-800 cursor-pointer"
                      >
                        +
                      </button>
                    </div>
                  </div>

                  <div className="space-y-2 py-2 border-t border-slate-200 dark:border-slate-800">
                    <div className="flex items-center justify-between">
                      <span className="text-xs font-semibold">Site Controls</span>
                      <span className={`text-[11px] ${subtleText}`}>This site</span>
                    </div>
                    <div className="grid grid-cols-1 gap-1.5">
                      {(['Location', 'Camera', 'Microphone', 'Pop-ups', 'Notifications', 'Autoplay', 'JavaScript', 'Cookies'] as SitePermissionType[]).map((type) => {
                        const host = extractHost(activeTab.url).replace(/^www\./, '');
                        const eff = getEffectivePermission(host, type);
                        return (
                          <div key={type} className="flex items-center justify-between gap-2 text-xs">
                            <span className="flex items-center gap-1.5">
                              <span>{type}</span>
                              {eff.isCustom && (
                                <span className={`text-[10px] ${subtleText}`}>(custom)</span>
                              )}
                            </span>
                            <button
                              type="button"
                              onClick={() => onUpsertPermission(host, type, !eff.allowed)}
                              className={`px-2 py-0.5 rounded text-[11px] font-medium border cursor-pointer ${
                                eff.allowed
                                  ? 'border-blue-600/40 bg-blue-50 dark:bg-blue-950/60 text-blue-700 dark:text-blue-300'
                                  : 'border-slate-300 dark:border-slate-700 text-slate-600 dark:text-slate-400'
                              }`}
                            >
                              {eff.allowed ? 'Allowed' : 'Blocked'}
                            </button>
                          </div>
                        );
                      })}
                    </div>
                  </div>
                </>
              )}

              {isHome ? (
                <p className={`text-xs leading-relaxed ${subtleText}`}>
                  No remote website is loaded on this tab. Invalid SSL certificates are always blocked in the Android WebView implementation, and third-party tracker blocking runs locally.
                </p>
              ) : currentInspection ? (
                <dl className="text-xs space-y-1.5 pt-2 border-t border-slate-200 dark:border-slate-800">
                  <div className="flex justify-between gap-3">
                    <dt className={subtleText}>Reachable</dt>
                    <dd className="tabular-nums">
                      {currentInspection.reachable ? `Yes (HTTP ${currentInspection.status ?? '—'})` : 'No'}
                    </dd>
                  </div>
                  {currentInspection.redirectLocation && (
                    <div className="flex justify-between gap-3">
                      <dt className={subtleText}>Redirects to</dt>
                      <dd className="font-mono truncate max-w-[200px]">{currentInspection.redirectLocation}</dd>
                    </div>
                  )}
                  <div className="flex justify-between gap-3">
                    <dt className={subtleText}>HSTS header</dt>
                    <dd>{currentInspection.hstsEnabled ? 'Present' : 'Not detected'}</dd>
                  </div>
                </dl>
              ) : (
                <p className={`text-xs pt-1 border-t border-slate-200 dark:border-slate-800 ${subtleText}`}>
                  {inspectingUrl ? 'Checking connection details...' : 'Click Refresh to check connection details.'}
                </p>
              )}

              <div className="flex items-center justify-between gap-2 pt-2 border-t border-slate-200 dark:border-slate-800">
                {!isHome ? (
                  <button
                    type="button"
                    onClick={() => {
                      setPages((prev) => {
                        const next = { ...prev };
                        delete next[activeTab.url];
                        return next;
                      });
                      setShowSecurityPanel(false);
                      void inspectUrl(activeTab.url);
                      void fetchLivePage(activeTab.url, activeTab.id, activeTab.isDesktopMode);
                      setNotice('Cleared cached copy and reloaded page.');
                    }}
                    className="text-xs font-medium text-slate-600 dark:text-slate-300 hover:underline cursor-pointer"
                  >
                    Reload fresh
                  </button>
                ) : (
                  <span />
                )}
                <button
                  type="button"
                  onClick={openPermissionsOverlay}
                  className="text-xs font-medium text-blue-700 dark:text-blue-400 hover:underline cursor-pointer"
                >
                  All site controls
                </button>
              </div>
            </div>
          )}
        </div>

        {/* Optional Bookmarks Quick Bar on Desktop/Tablet */}
        {deviceFrame !== 'phone' && !isIncognito && settings.showBookmarksBar && bookmarks.length > 0 && overlay === 'none' && (
          <div className={`hidden sm:flex items-center gap-3 px-4 py-1.5 border-b text-xs overflow-x-auto ${barSurface}`}>
            {bookmarks.slice(0, 8).map((bm) => (
              <button
                key={bm.id}
                type="button"
                onClick={() => navigateActiveTab(bm.url)}
                className="inline-flex items-center gap-1.5 text-slate-700 dark:text-slate-300 hover:text-blue-700 dark:hover:text-blue-400 whitespace-nowrap shrink-0 cursor-pointer"
              >
                <Bookmark className="w-3 h-3 opacity-60" />
                <span>{bm.title}</span>
              </button>
            ))}
          </div>
        )}

        {/* Loading Progress Indicator */}
        {loadingPage && (
          <div className="h-0.5 w-full bg-blue-100 dark:bg-blue-950 overflow-hidden">
            <div className="h-full w-2/5 bg-blue-600 dark:bg-blue-400 animate-pulse" />
          </div>
        )}

        {/* Voice Search Live Listening Banner */}
        {(voice.listening || voice.error) && (
          <div
            className={`px-4 py-2.5 text-xs border-b flex flex-wrap items-center justify-between gap-3 ${
              voice.error
                ? 'bg-red-50 dark:bg-red-950/50 text-red-900 dark:text-red-200 border-red-200 dark:border-red-900'
                : 'bg-blue-50 dark:bg-blue-950/60 text-blue-950 dark:text-blue-100 border-blue-200 dark:border-blue-900'
            }`}
          >
            <div className="flex items-center gap-2.5 min-w-0">
              <span
                className={`w-2.5 h-2.5 rounded-full shrink-0 ${
                  voice.error ? 'bg-red-600' : 'bg-red-500 animate-pulse'
                }`}
              />
              <span className="font-medium truncate">
                {voice.error
                  ? voice.error
                  : voice.transcript
                    ? `"${voice.transcript}"`
                    : 'Listening... speak your search or question'}
              </span>
            </div>
            <div className="flex items-center gap-2 shrink-0">
              {voice.listening && (
                <button
                  type="button"
                  onClick={voice.stop}
                  className="px-2.5 py-1 rounded-md bg-blue-700 text-white font-medium cursor-pointer"
                >
                  Done
                </button>
              )}
              <button
                type="button"
                onClick={voice.error ? voice.clearError : voice.cancel}
                className="px-2 py-1 font-medium hover:underline cursor-pointer"
              >
                {voice.error ? 'Dismiss' : 'Cancel'}
              </button>
            </div>
          </div>
        )}

        {/* Inline Notice Banner */}
        {notice && (
          <div className="px-4 py-2 text-xs font-medium bg-blue-50 dark:bg-blue-950/60 text-blue-900 dark:text-blue-200 border-b border-blue-200 dark:border-blue-900 flex items-center justify-between gap-3">
            <span>{notice}</span>
            <button type="button" onClick={() => setNotice(null)} className="cursor-pointer">
              <X className="w-3.5 h-3.5" />
            </button>
          </div>
        )}

        {/* Main Viewport Area */}
        <div
          className="flex-1 overflow-y-auto flex flex-col"
          style={{ fontSize: `${settings.textSizePercent}%` }}
        >
          {overlay === 'ai' ? (
            <AiModeView
              turns={aiTurns}
              isIncognito={isIncognito}
              activePage={
                currentPage && currentPage.kind !== 'error'
                  ? {
                      title: currentPage.title || currentPage.host,
                      url: currentPage.finalUrl || currentPage.requestedUrl,
                      host: currentPage.host,
                    }
                  : undefined
              }
              attachedPage={attachedAiPage}
              onDetachPage={() => setAttachedAiPage(null)}
              onSummarizePage={summarizeActivePage}
              onAsk={(q, mode) => void askAiMode(q, mode)}
              onNewChat={() => {
                setAiTurns([]);
                setAttachedAiPage(null);
              }}
              onOpenUrl={(url) => navigateActiveTab(url)}
              onVoiceStart={voice.start}
              onBackHome={() => {
                setOverlay('none');
                goHome();
              }}
            />
          ) : overlay === 'tabs' ? (
            <div className="p-5 sm:p-6 space-y-5 flex-1">
              <div className="flex flex-wrap items-center justify-between gap-3">
                <div className="flex items-center gap-1 p-1 rounded-lg bg-slate-100 dark:bg-slate-800">
                  <button
                    type="button"
                    onClick={() => setTabSection('normal')}
                    className={`px-3 py-1.5 text-xs font-medium rounded-md whitespace-nowrap cursor-pointer ${
                      tabSection === 'normal'
                        ? 'bg-white dark:bg-slate-950 text-slate-900 dark:text-slate-100 shadow-xs'
                        : 'text-slate-600 dark:text-slate-400'
                    }`}
                  >
                    Tabs ({normalTabCount})
                  </button>
                  <button
                    type="button"
                    onClick={() => setTabSection('private')}
                    className={`px-3 py-1.5 text-xs font-medium rounded-md whitespace-nowrap cursor-pointer ${
                      tabSection === 'private'
                        ? 'bg-white dark:bg-slate-950 text-slate-900 dark:text-slate-100 shadow-xs'
                        : 'text-slate-600 dark:text-slate-400'
                    }`}
                  >
                    Private ({incognitoTabCount})
                  </button>
                </div>
                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={() => openNewTab(tabSection === 'private')}
                    className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium rounded-lg bg-blue-700 text-white hover:bg-blue-800 cursor-pointer"
                  >
                    <Plus className="w-3.5 h-3.5" />
                    <span>{tabSection === 'private' ? 'New Private Tab' : 'New Tab'}</span>
                  </button>
                  <button
                    type="button"
                    onClick={() => closeAllTabs(tabSection === 'private')}
                    className="px-3 py-1.5 text-xs font-medium rounded-lg border border-slate-300 dark:border-slate-700 hover:bg-slate-100 dark:hover:bg-slate-800 cursor-pointer"
                  >
                    Close All
                  </button>
                  <button
                    type="button"
                    onClick={() => setOverlay('none')}
                    className="px-3 py-1.5 text-xs font-medium hover:underline cursor-pointer"
                  >
                    Done
                  </button>
                </div>
              </div>

              {tabs.filter((t) => (tabSection === 'private' ? t.isIncognito : !t.isIncognito)).length === 0 ? (
                <div className="py-16 text-center space-y-2">
                  <p className="text-sm font-medium">
                    {tabSection === 'private' ? 'No private tabs open' : 'No tabs open'}
                  </p>
                  <p className={`text-xs max-w-md mx-auto ${subtleText}`}>
                    Private tabs keep browsing out of local history and clear private tab state when closed. They do not guarantee anonymity from websites, networks, or ISPs.
                  </p>
                </div>
              ) : (
                <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-3">
                  {tabs
                    .filter((t) => (tabSection === 'private' ? t.isIncognito : !t.isIncognito))
                    .map((tab) => {
                      const active = tab.id === activeTab.id;
                      return (
                        <div
                          key={tab.id}
                          onClick={() => {
                            setActiveTabId(tab.id);
                            setOverlay('none');
                          }}
                          className={`p-4 rounded-xl border cursor-pointer transition-colors flex flex-col justify-between min-h-[112px] ${
                            active
                              ? 'border-blue-600 bg-blue-50/40 dark:bg-blue-950/30'
                              : 'border-slate-200 dark:border-slate-800 hover:bg-slate-50 dark:hover:bg-slate-800/50'
                          }`}
                        >
                          <div className="flex items-start justify-between gap-2">
                            <span className="text-sm font-semibold truncate">{tab.title}</span>
                            <button
                              type="button"
                              aria-label="Close tab"
                              onClick={(e) => {
                                e.stopPropagation();
                                closeTab(tab.id);
                              }}
                              className="p-1 rounded hover:bg-slate-200 dark:hover:bg-slate-700 cursor-pointer"
                            >
                              <X className="w-3.5 h-3.5" />
                            </button>
                          </div>
                          <div className={`text-xs font-mono truncate ${subtleText}`}>
                            {tab.url === HOME_URL
                              ? tab.isIncognito
                                ? 'Private Home'
                                : 'Home Screen'
                              : extractHost(tab.url) || tab.url}
                          </div>
                        </div>
                      );
                    })}
                </div>
              )}
            </div>
          ) : overlay === 'bookmarks' ? (
            <div className="p-5 sm:p-6 space-y-6 flex-1">
              <div className="flex items-center justify-between gap-3">
                <h2 className="text-xl font-semibold">Bookmarks</h2>
                <button
                  type="button"
                  onClick={() => setOverlay('none')}
                  className="text-sm font-medium text-blue-700 dark:text-blue-400 hover:underline cursor-pointer"
                >
                  Back to Browser
                </button>
              </div>

              <form onSubmit={handleBookmarkFormSubmit} className="grid grid-cols-1 sm:grid-cols-12 gap-2.5">
                <input
                  type="text"
                  value={bmTitle}
                  onChange={(e) => setBmTitle(e.target.value)}
                  placeholder="Title"
                  className="sm:col-span-3 px-3 py-2 text-sm rounded-lg border border-slate-300 dark:border-slate-700 bg-transparent"
                />
                <input
                  type="text"
                  value={bmUrl}
                  onChange={(e) => setBmUrl(e.target.value)}
                  placeholder="https://example.com"
                  className="sm:col-span-5 px-3 py-2 text-sm rounded-lg border border-slate-300 dark:border-slate-700 bg-transparent font-mono"
                />
                <input
                  type="text"
                  value={bmFolder}
                  onChange={(e) => setBmFolder(e.target.value)}
                  placeholder="Folder"
                  className="sm:col-span-2 px-3 py-2 text-sm rounded-lg border border-slate-300 dark:border-slate-700 bg-transparent"
                />
                <button
                  type="submit"
                  className="sm:col-span-2 px-4 py-2 text-sm font-medium rounded-lg bg-blue-700 text-white hover:bg-blue-800 cursor-pointer"
                >
                  {editingBmId ? 'Update' : 'Add'}
                </button>
              </form>

              <div className="flex flex-wrap gap-1.5">
                {folders.map((folder) => (
                  <button
                    key={folder}
                    type="button"
                    onClick={() => setBookmarkFolder(folder)}
                    className={`px-3 py-1 text-xs font-medium rounded-md cursor-pointer ${
                      bookmarkFolder === folder
                        ? 'bg-blue-700 text-white'
                        : 'bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300'
                    }`}
                  >
                    {folder}
                  </button>
                ))}
              </div>

              {filteredBookmarks.length === 0 ? (
                <p className={`py-10 text-sm text-center ${subtleText}`}>
                  No saved bookmarks in this folder yet.
                </p>
              ) : (
                <div className="divide-y divide-slate-200 dark:divide-slate-800 border-t border-b border-slate-200 dark:border-slate-800">
                  {filteredBookmarks.map((bm) => (
                    <div key={bm.id} className="py-3 flex items-center justify-between gap-3">
                      <button
                        type="button"
                        onClick={() => navigateActiveTab(bm.url)}
                        className="text-left min-w-0 flex-1 cursor-pointer"
                      >
                        <div className="text-sm font-medium truncate hover:text-blue-700 dark:hover:text-blue-400">
                          {bm.title}
                        </div>
                        <div className={`text-xs truncate ${subtleText}`}>
                          {bm.folder} · {bm.url}
                        </div>
                      </button>
                      <div className="flex items-center gap-1 shrink-0">
                        <button
                          type="button"
                          onClick={() => {
                            setEditingBmId(bm.id);
                            setBmTitle(bm.title);
                            setBmUrl(bm.url);
                            setBmFolder(bm.folder);
                          }}
                          className="px-2.5 py-1 text-xs font-medium rounded hover:bg-slate-100 dark:hover:bg-slate-800 cursor-pointer"
                        >
                          Edit
                        </button>
                        <button
                          type="button"
                          aria-label={`Delete ${bm.title}`}
                          onClick={() => onDeleteBookmark(bm.id)}
                          className="p-1.5 rounded hover:bg-slate-100 dark:hover:bg-slate-800 cursor-pointer"
                        >
                          <Trash2 className="w-4 h-4 text-slate-500" />
                        </button>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          ) : overlay === 'history' ? (
            <div className="p-5 sm:p-6 space-y-5 flex-1">
              <div className="flex flex-wrap items-center justify-between gap-3">
                <h2 className="text-xl font-semibold">Browsing History</h2>
                <div className="flex items-center gap-3">
                  {confirmClearHistory ? (
                    <>
                      <button
                        type="button"
                        onClick={() => {
                          onClearHistory();
                          setConfirmClearHistory(false);
                        }}
                        className="px-3 py-1.5 text-xs font-medium rounded-lg bg-red-600 text-white hover:bg-red-700 cursor-pointer"
                      >
                        Confirm Clear
                      </button>
                      <button
                        type="button"
                        onClick={() => setConfirmClearHistory(false)}
                        className="text-xs font-medium cursor-pointer"
                      >
                        Cancel
                      </button>
                    </>
                  ) : (
                    <button
                      type="button"
                      disabled={history.length === 0}
                      onClick={() => setConfirmClearHistory(true)}
                      className="px-3 py-1.5 text-xs font-medium rounded-lg border border-slate-300 dark:border-slate-700 disabled:opacity-40 cursor-pointer"
                    >
                      Clear All
                    </button>
                  )}
                  <button
                    type="button"
                    onClick={() => setOverlay('none')}
                    className="text-sm font-medium text-blue-700 dark:text-blue-400 hover:underline cursor-pointer"
                  >
                    Back
                  </button>
                </div>
              </div>

              <input
                type="text"
                value={historyFilter}
                onChange={(e) => setHistoryFilter(e.target.value)}
                placeholder="Search history..."
                className="w-full max-w-md px-3.5 py-2 text-sm rounded-lg border border-slate-300 dark:border-slate-700 bg-transparent"
              />

              {filteredHistory.length === 0 ? (
                <p className={`py-10 text-sm text-center ${subtleText}`}>
                  {historyFilter ? 'No matching history entries.' : 'No browsing history recorded yet. Private tabs are never saved.'}
                </p>
              ) : (
                <div className="divide-y divide-slate-200 dark:divide-slate-800 border-t border-b border-slate-200 dark:border-slate-800">
                  {filteredHistory.map((item) => (
                    <div key={item.id} className="py-3 flex items-center justify-between gap-3">
                      <button
                        type="button"
                        onClick={() => navigateActiveTab(item.url)}
                        className="text-left min-w-0 flex-1 cursor-pointer"
                      >
                        <div className="text-sm font-medium truncate hover:text-blue-700 dark:hover:text-blue-400">
                          {item.title}
                        </div>
                        <div className={`text-xs truncate tabular-nums ${subtleText}`}>
                          {new Date(item.visitedAt).toLocaleString()} · {item.url}
                        </div>
                      </button>
                      <button
                        type="button"
                        aria-label="Remove history entry"
                        onClick={() => onDeleteHistory(item.id)}
                        className="p-1.5 rounded hover:bg-slate-100 dark:hover:bg-slate-800 cursor-pointer"
                      >
                        <X className="w-4 h-4 text-slate-500" />
                      </button>
                    </div>
                  ))}
                </div>
              )}
            </div>
          ) : overlay === 'downloads' ? (
            <div className="p-5 sm:p-6 space-y-5 flex-1">
              <div className="flex flex-wrap items-center justify-between gap-3">
                <h2 className="text-xl font-semibold">Downloads</h2>
                <div className="flex items-center gap-3">
                  <button
                    type="button"
                    onClick={onStartZipDownload}
                    className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium rounded-lg bg-blue-700 text-white hover:bg-blue-800 cursor-pointer"
                  >
                    <Download className="w-3.5 h-3.5" />
                    <span>Download Android Project ZIP</span>
                  </button>
                  {downloads.length > 0 && (
                    <button
                      type="button"
                      onClick={onClearDownloads}
                      className="px-3 py-1.5 text-xs font-medium rounded-lg border border-slate-300 dark:border-slate-700 cursor-pointer"
                    >
                      Clear List
                    </button>
                  )}
                  <button
                    type="button"
                    onClick={() => setOverlay('none')}
                    className="text-sm font-medium text-blue-700 dark:text-blue-400 hover:underline cursor-pointer"
                  >
                    Back
                  </button>
                </div>
              </div>

              {downloads.length === 0 ? (
                <div className="py-12 text-center space-y-2">
                  <p className="text-sm font-medium">No downloads yet</p>
                  <p className={`text-xs max-w-md mx-auto ${subtleText}`}>
                    Click "Download Android Project ZIP" above to trigger a real streamed file download with live byte progress.
                  </p>
                </div>
              ) : (
                <div className="divide-y divide-slate-200 dark:divide-slate-800 border-t border-b border-slate-200 dark:border-slate-800">
                  {downloads.map((dl) => {
                    const pct =
                      dl.totalBytes && dl.totalBytes > 0
                        ? Math.min(100, Math.round((dl.receivedBytes / dl.totalBytes) * 100))
                        : null;
                    return (
                      <div key={dl.id} className="py-3.5 space-y-2">
                        <div className="flex items-center justify-between gap-3">
                          <div className="min-w-0">
                            <div className="text-sm font-medium truncate">{dl.filename}</div>
                            <div className={`text-xs tabular-nums ${dl.status === 'failed' ? 'text-red-600' : subtleText}`}>
                              {dl.status === 'completed'
                                ? `Completed · ${formatBytes(dl.receivedBytes)}`
                                : dl.status === 'failed'
                                  ? dl.error ?? 'Download failed'
                                  : pct !== null
                                    ? `Downloading · ${pct}% (${formatBytes(dl.receivedBytes)} / ${formatBytes(dl.totalBytes ?? 0)})`
                                    : `Downloading · ${formatBytes(dl.receivedBytes)}`}
                            </div>
                          </div>
                          <button
                            type="button"
                            aria-label="Remove download item"
                            onClick={() => onDeleteDownload(dl.id)}
                            className="p-1.5 rounded hover:bg-slate-100 dark:hover:bg-slate-800 cursor-pointer"
                          >
                            <Trash2 className="w-4 h-4 text-slate-500" />
                          </button>
                        </div>
                        {dl.status === 'running' && (
                          <div className="h-1.5 rounded-full bg-slate-200 dark:bg-slate-800 overflow-hidden">
                            <div
                              className="h-full bg-blue-600 transition-all"
                              style={{ width: `${pct ?? 40}%` }}
                            />
                          </div>
                        )}
                      </div>
                    );
                  })}
                </div>
              )}
            </div>
          ) : overlay === 'permissions' ? (
            <div className="p-5 sm:p-6 space-y-7 flex-1 max-w-3xl">
              <div className="flex flex-wrap items-center justify-between gap-3">
                <div>
                  <h2 className="text-xl font-semibold">Site Controls &amp; Permissions</h2>
                  <p className={`text-xs mt-0.5 ${subtleText}`}>
                    Global defaults and per-website overrides for Desktop site, privacy, and device access.
                  </p>
                </div>
                <div className="flex items-center gap-3">
                  {sitePermissions.length > 0 && (
                    <button
                      type="button"
                      onClick={() => {
                        onClearPermissions();
                        setNotice('All site control overrides reset.');
                      }}
                      className="px-3 py-1.5 text-xs font-medium rounded-lg border border-slate-300 dark:border-slate-700 cursor-pointer"
                    >
                      Reset Overrides
                    </button>
                  )}
                  <button
                    type="button"
                    onClick={() => setOverlay('none')}
                    className="text-sm font-medium text-blue-700 dark:text-blue-400 hover:underline cursor-pointer"
                  >
                    Back
                  </button>
                </div>
              </div>

              <div className="space-y-2">
                <h3 className="text-xs font-semibold uppercase tracking-wider text-blue-700 dark:text-blue-400">
                  Global Defaults
                </h3>
                <div className="divide-y divide-slate-200 dark:divide-slate-800 border-t border-b border-slate-200 dark:border-slate-800">
                  <ToggleRow
                    label="Desktop site mode by default"
                    description="New tabs and sites without a custom override request desktop layout"
                    checked={settings.desktopSiteDefault}
                    onChange={(v) => onUpdateSettings({ desktopSiteDefault: v })}
                  />
                  <ToggleRow
                    label="Allow JavaScript"
                    description="Default script permission for websites"
                    checked={settings.javascriptEnabled}
                    onChange={(v) => onUpdateSettings({ javascriptEnabled: v })}
                  />
                  <ToggleRow
                    label="Allow cookies"
                    description="Keep sites signed in for normal browsing tabs"
                    checked={settings.cookiesEnabled}
                    onChange={(v) => onUpdateSettings({ cookiesEnabled: v })}
                  />
                  <ToggleRow
                    label="Block pop-ups & unsolicited redirects"
                    description="Stop automatic windows opened without user tap"
                    checked={settings.blockPopups}
                    onChange={(v) => onUpdateSettings({ blockPopups: v })}
                  />
                  <ToggleRow
                    label="Allow media autoplay"
                    description="Let websites play audio or video automatically without tapping"
                    checked={settings.autoplayMedia}
                    onChange={(v) => onUpdateSettings({ autoplayMedia: v })}
                  />
                </div>
              </div>

              <div className="space-y-4">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <h3 className="text-xs font-semibold uppercase tracking-wider text-blue-700 dark:text-blue-400">
                    Per-Site Overrides ({sitePermissions.length})
                  </h3>
                  {sitePermissions.length > 0 && (
                    <input
                      type="text"
                      value={permFilter}
                      onChange={(e) => setPermFilter(e.target.value)}
                      placeholder="Filter by domain..."
                      className="px-3 py-1 text-xs rounded-lg border border-slate-300 dark:border-slate-700 bg-transparent"
                    />
                  )}
                </div>

                <form onSubmit={handlePermissionSubmit} className="grid grid-cols-1 sm:grid-cols-12 gap-2.5">
                  <input
                    type="text"
                    value={permHost}
                    onChange={(e) => setPermHost(e.target.value)}
                    placeholder="example.org"
                    className="sm:col-span-5 px-3 py-2 text-sm rounded-lg border border-slate-300 dark:border-slate-700 bg-transparent font-mono"
                  />
                  <select
                    value={permType}
                    onChange={(e) => setPermType(e.target.value as SitePermissionType)}
                    className="sm:col-span-3 px-3 py-2 text-sm rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900"
                  >
                    {SITE_PERMISSION_TYPES.map((t) => (
                      <option key={t} value={t}>
                        {t}
                      </option>
                    ))}
                  </select>
                  <select
                    value={permAllowed ? 'allow' : 'block'}
                    onChange={(e) => setPermAllowed(e.target.value === 'allow')}
                    className="sm:col-span-2 px-3 py-2 text-sm rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900"
                  >
                    <option value="block">Block / Off</option>
                    <option value="allow">Allow / On</option>
                  </select>
                  <button
                    type="submit"
                    className="sm:col-span-2 px-4 py-2 text-sm font-medium rounded-lg bg-blue-700 text-white hover:bg-blue-800 cursor-pointer"
                  >
                    Save
                  </button>
                </form>

                {sitePermissions.filter((p) => !permFilter.trim() || p.host.includes(permFilter.trim().toLowerCase())).length === 0 ? (
                  <p className={`py-6 text-sm ${subtleText}`}>
                    {sitePermissions.length === 0
                      ? 'No saved per-site overrides yet. Toggle Desktop site or add a domain rule above.'
                      : 'No site overrides match your filter.'}
                  </p>
                ) : (
                  <div className="divide-y divide-slate-200 dark:divide-slate-800 border-t border-b border-slate-200 dark:border-slate-800">
                    {sitePermissions
                      .filter((p) => !permFilter.trim() || p.host.includes(permFilter.trim().toLowerCase()))
                      .map((perm) => (
                        <div key={perm.id} className="py-3 flex items-center justify-between gap-3">
                          <div className="min-w-0">
                            <div className="text-sm font-medium font-mono truncate">{perm.host}</div>
                            <div className={`text-xs ${subtleText}`}>
                              {perm.type} ·{' '}
                              {perm.type === 'Desktop site'
                                ? perm.allowed
                                  ? 'Desktop layout'
                                  : 'Mobile layout'
                                : perm.allowed
                                  ? 'Allowed'
                                  : 'Blocked'}
                            </div>
                          </div>
                          <div className="flex items-center gap-2 shrink-0">
                            <button
                              type="button"
                              onClick={() => onUpsertPermission(perm.host, perm.type, !perm.allowed)}
                              className={`px-2.5 py-1 text-xs font-medium rounded border cursor-pointer ${
                                perm.allowed
                                  ? 'border-blue-600/40 bg-blue-50 dark:bg-blue-950/60 text-blue-700 dark:text-blue-300'
                                  : 'border-slate-300 dark:border-slate-700'
                              }`}
                            >
                              {perm.type === 'Desktop site'
                                ? perm.allowed
                                  ? 'On'
                                  : 'Off'
                                : perm.allowed
                                  ? 'Allowed'
                                  : 'Blocked'}
                            </button>
                            <button
                              type="button"
                              aria-label="Delete rule"
                              onClick={() => onDeletePermission(perm.id)}
                              className="p-1.5 rounded hover:bg-slate-100 dark:hover:bg-slate-800 cursor-pointer"
                            >
                              <Trash2 className="w-4 h-4 text-slate-500" />
                            </button>
                          </div>
                        </div>
                      ))}
                  </div>
                )}
              </div>
            </div>
          ) : overlay === 'settings' ? (
            <div className="p-5 sm:p-6 space-y-8 flex-1 max-w-3xl">
              <div className="flex items-center justify-between gap-3">
                <h2 className="text-xl font-semibold">Browser Settings</h2>
                <button
                  type="button"
                  onClick={() => setOverlay('none')}
                  className="text-sm font-medium text-blue-700 dark:text-blue-400 hover:underline cursor-pointer"
                >
                  Done
                </button>
              </div>

              {/* General */}
              <div className="space-y-2">
                <h3 className="text-xs font-semibold uppercase tracking-wider text-blue-700 dark:text-blue-400">
                  General
                </h3>
                <div className="divide-y divide-slate-200 dark:divide-slate-800 border-t border-b border-slate-200 dark:border-slate-800">
                  <SettingRow label="Default search engine" description="Used when typing keywords in the address bar">
                    <select
                      value={settings.searchEngine}
                      onChange={(e) => onUpdateSettings({ searchEngine: e.target.value as BrowserSettings['searchEngine'] })}
                      className="px-3 py-1.5 text-sm rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900"
                    >
                      {SEARCH_ENGINES.map((engine) => (
                        <option key={engine.id} value={engine.id}>
                          {engine.name}
                        </option>
                      ))}
                    </select>
                  </SettingRow>

                  <SettingRow label="Theme" description="Applies to the companion interface and browser view">
                    <select
                      value={settings.themeMode}
                      onChange={(e) => onUpdateSettings({ themeMode: e.target.value as ThemeMode })}
                      className="px-3 py-1.5 text-sm rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900"
                    >
                      <option value="light">Light</option>
                      <option value="dark">Dark</option>
                      <option value="system">Follow system</option>
                    </select>
                  </SettingRow>

                  <SettingRow label="Theme wallpaper" description="Choose from wallpaper gallery or upload an image">
                    <div className="flex flex-col gap-2.5 items-end">
                      <div className="flex flex-wrap gap-1.5">
                        {[
                          { name: 'None', url: '' },
                          { name: 'Fluid Dark', url: themeFluidBg },
                          { name: 'Emerald Forest', url: themeForestBg },
                          { name: 'Sunset Ocean', url: themeSunsetBg },
                        ].map((item) => {
                          const isSelected = resolveWallpaperUrl(settings.customThemeWallpaper) === item.url;
                          return (
                          <button
                            key={item.name}
                            type="button"
                            onClick={() => onUpdateSettings({ customThemeWallpaper: item.url })}
                            className={`px-2.5 py-1 text-xs rounded-lg border transition-colors cursor-pointer ${
                              isSelected
                                ? 'bg-blue-700 border-blue-700 text-white'
                                : 'border-slate-300 dark:border-slate-700 hover:bg-slate-100 dark:hover:bg-slate-800'
                            }`}
                          >
                            {item.name}
                          </button>
                        );
                        })}
                      </div>
                      <label className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium rounded-lg border border-slate-300 dark:border-slate-700 hover:bg-slate-100 dark:hover:bg-slate-800 cursor-pointer">
                        <span>Upload image</span>
                        <input
                          type="file"
                          accept="image/*"
                          className="hidden"
                          onChange={(e) => {
                            const file = e.target.files?.[0];
                            if (!file) return;
                            const reader = new FileReader();
                            reader.onload = () => {
                              if (typeof reader.result === 'string') {
                                onUpdateSettings({ customThemeWallpaper: reader.result });
                                setNotice('Custom theme wallpaper uploaded successfully.');
                              }
                            };
                            reader.readAsDataURL(file);
                          }}
                        />
                      </label>
                    </div>
                  </SettingRow>

                  <SettingRow label="Homepage" description="Enter osei://home or an https:// address">
                    <input
                      type="text"
                      value={settings.homepageUrl}
                      onChange={(e) => onUpdateSettings({ homepageUrl: e.target.value })}
                      className="w-56 px-3 py-1.5 text-xs font-mono rounded-lg border border-slate-300 dark:border-slate-700 bg-transparent"
                    />
                  </SettingRow>

                  <SettingRow label="Default download folder" description="Configured on Android via DownloadManager">
                    <input
                      type="text"
                      value={settings.downloadDirectory}
                      onChange={(e) => onUpdateSettings({ downloadDirectory: e.target.value })}
                      className="w-56 px-3 py-1.5 text-xs font-mono rounded-lg border border-slate-300 dark:border-slate-700 bg-transparent"
                    />
                  </SettingRow>
                </div>
              </div>

              {/* Display & Accessibility */}
              <div className="space-y-2">
                <h3 className="text-xs font-semibold uppercase tracking-wider text-blue-700 dark:text-blue-400">
                  Display &amp; Accessibility
                </h3>
                <div className="divide-y divide-slate-200 dark:divide-slate-800 border-t border-b border-slate-200 dark:border-slate-800">
                  <ToggleRow
                    label="Desktop site mode by default"
                    description="New tabs request desktop User-Agent & layout automatically"
                    checked={settings.desktopSiteDefault}
                    onChange={(v) => onUpdateSettings({ desktopSiteDefault: v })}
                  />
                  <ToggleRow
                    label="Show bookmarks bar"
                    description="Display quick bookmark links beneath the address bar on wider screens"
                    checked={settings.showBookmarksBar}
                    onChange={(v) => onUpdateSettings({ showBookmarksBar: v })}
                  />
                  <ToggleRow
                    label="Wide page layout"
                    description="Expand live article and website content across wider viewports"
                    checked={settings.wideReaderLayout}
                    onChange={(v) => onUpdateSettings({ wideReaderLayout: v })}
                  />
                  <SettingRow label="Text size" description={`${settings.textSizePercent}% scale across pages`}>
                    <div className="flex items-center gap-3">
                      <input
                        type="range"
                        min={80}
                        max={150}
                        step={5}
                        value={settings.textSizePercent}
                        onChange={(e) => onUpdateSettings({ textSizePercent: Number(e.target.value) })}
                        className="w-32 accent-blue-700"
                      />
                      {settings.textSizePercent !== 100 && (
                        <button
                          type="button"
                          onClick={() => onUpdateSettings({ textSizePercent: 100 })}
                          className="text-xs font-medium text-blue-700 dark:text-blue-400 hover:underline cursor-pointer"
                        >
                          Reset
                        </button>
                      )}
                    </div>
                  </SettingRow>
                </div>
              </div>

              {/* Privacy & Security */}
              <div className="space-y-2">
                <h3 className="text-xs font-semibold uppercase tracking-wider text-blue-700 dark:text-blue-400">
                  Privacy &amp; Security
                </h3>
                <div className="divide-y divide-slate-200 dark:divide-slate-800 border-t border-b border-slate-200 dark:border-slate-800">
                  <ToggleRow
                    label="Block known trackers & ad scripts"
                    description="Local third-party domain filter inside Android WebView"
                    checked={settings.blockTrackers}
                    onChange={(v) => onUpdateSettings({ blockTrackers: v })}
                  />
                  <ToggleRow
                    label="Upgrade HTTP links to HTTPS"
                    description="Automatically prefer encrypted connections"
                    checked={settings.httpsUpgradeEnabled}
                    onChange={(v) => onUpdateSettings({ httpsUpgradeEnabled: v })}
                  />
                  <ToggleRow
                    label="Allow JavaScript"
                    description="Required for most modern web applications"
                    checked={settings.javascriptEnabled}
                    onChange={(v) => onUpdateSettings({ javascriptEnabled: v })}
                  />
                  <ToggleRow
                    label="Allow cookies"
                    description="Keep you signed in on websites in normal tabs"
                    checked={settings.cookiesEnabled}
                    onChange={(v) => onUpdateSettings({ cookiesEnabled: v })}
                  />
                  <ToggleRow
                    label="Block third-party cookies"
                    description="Recommended default for cross-site privacy"
                    checked={settings.blockThirdPartyCookies}
                    onChange={(v) => onUpdateSettings({ blockThirdPartyCookies: v })}
                  />
                  <ToggleRow
                    label="Block pop-ups & unsolicited redirects"
                    description="Prevent websites from opening unrequested windows"
                    checked={settings.blockPopups}
                    onChange={(v) => onUpdateSettings({ blockPopups: v })}
                  />
                  <ToggleRow
                    label="Allow media autoplay"
                    description="Allow websites to play video or audio automatically"
                    checked={settings.autoplayMedia}
                    onChange={(v) => onUpdateSettings({ autoplayMedia: v })}
                  />
                  <ToggleRow
                    label="Send Do Not Track & GPC headers"
                    description="Included on Android WebView requests"
                    checked={settings.doNotTrack}
                    onChange={(v) => onUpdateSettings({ doNotTrack: v })}
                  />
                  <ToggleRow
                    label="Block unsafe downloads"
                    description="Warn on executables, APKs, and unencrypted HTTP files"
                    checked={settings.blockUnsafeDownloads}
                    onChange={(v) => onUpdateSettings({ blockUnsafeDownloads: v })}
                  />
                  <ToggleRow
                    label="Save browsing history"
                    description="Normal tabs only; private tabs never record history"
                    checked={settings.saveHistory}
                    onChange={(v) => onUpdateSettings({ saveHistory: v })}
                  />
                </div>
              </div>

              {/* Site Controls & Data */}
              <div className="space-y-2">
                <h3 className="text-xs font-semibold uppercase tracking-wider text-blue-700 dark:text-blue-400">
                  Site Controls &amp; Data
                </h3>
                <div className="divide-y divide-slate-200 dark:divide-slate-800 border-t border-b border-slate-200 dark:border-slate-800">
                  <div className="py-4 flex items-center justify-between gap-4">
                    <div>
                      <div className="text-sm font-medium">Website permissions &amp; Desktop site overrides</div>
                      <div className={`text-xs ${subtleText}`}>
                        {sitePermissions.length} custom rule{sitePermissions.length === 1 ? '' : 's'} saved
                      </div>
                    </div>
                    <button
                      type="button"
                      onClick={openPermissionsOverlay}
                      className="px-3 py-1.5 text-xs font-medium rounded-lg border border-slate-300 dark:border-slate-700 hover:bg-slate-100 dark:hover:bg-slate-800 cursor-pointer"
                    >
                      Manage
                    </button>
                  </div>

                  <div className="py-4 space-y-3">
                    <div>
                      <div className="text-sm font-medium">Clear local browsing data</div>
                      <div className={`text-xs ${subtleText}`}>Remove selected items stored in this browser.</div>
                    </div>
                    <div className="flex flex-wrap gap-4 text-sm">
                      <label className="inline-flex items-center gap-2 cursor-pointer">
                        <input
                          type="checkbox"
                          checked={clearOpts.history}
                          onChange={(e) => setClearOpts((o) => ({ ...o, history: e.target.checked }))}
                          className="accent-blue-700"
                        />
                        <span>History</span>
                      </label>
                      <label className="inline-flex items-center gap-2 cursor-pointer">
                        <input
                          type="checkbox"
                          checked={clearOpts.bookmarks}
                          onChange={(e) => setClearOpts((o) => ({ ...o, bookmarks: e.target.checked }))}
                          className="accent-blue-700"
                        />
                        <span>Bookmarks</span>
                      </label>
                      <label className="inline-flex items-center gap-2 cursor-pointer">
                        <input
                          type="checkbox"
                          checked={clearOpts.downloads}
                          onChange={(e) => setClearOpts((o) => ({ ...o, downloads: e.target.checked }))}
                          className="accent-blue-700"
                        />
                        <span>Download list</span>
                      </label>
                      <label className="inline-flex items-center gap-2 cursor-pointer">
                        <input
                          type="checkbox"
                          checked={clearOpts.permissions}
                          onChange={(e) => setClearOpts((o) => ({ ...o, permissions: e.target.checked }))}
                          className="accent-blue-700"
                        />
                        <span>Site controls</span>
                      </label>
                      <label className="inline-flex items-center gap-2 cursor-pointer">
                        <input
                          type="checkbox"
                          checked={clearOpts.cache}
                          onChange={(e) => setClearOpts((o) => ({ ...o, cache: e.target.checked }))}
                          className="accent-blue-700"
                        />
                        <span>Cached pages</span>
                      </label>
                    </div>
                    <button
                      type="button"
                      onClick={() => {
                        onClearBrowsingData(clearOpts);
                        if (clearOpts.cache) {
                          setPages({});
                          setInspection({});
                        }
                        setNotice('Selected local browsing data cleared.');
                      }}
                      className="px-4 py-2 text-xs font-medium rounded-lg border border-red-300 dark:border-red-800 text-red-700 dark:text-red-400 hover:bg-red-50 dark:hover:bg-red-950/40 cursor-pointer"
                    >
                      Clear Selected Data
                    </button>
                  </div>
                </div>
              </div>

              {/* Reset & About */}
              <div className="divide-y divide-slate-200 dark:divide-slate-800 border-t border-b border-slate-200 dark:border-slate-800">
                <div className="py-4 flex flex-wrap items-center justify-between gap-3">
                  <div>
                    <div className="text-sm font-medium">Reset browser settings</div>
                    <div className={`text-xs ${subtleText}`}>Restore search engine, privacy, and display settings to defaults</div>
                  </div>
                  {confirmResetSettings ? (
                    <div className="flex items-center gap-2">
                      <button
                        type="button"
                        onClick={() => {
                          onResetSettings();
                          setConfirmResetSettings(false);
                          setNotice('All browser settings restored to defaults.');
                        }}
                        className="px-3 py-1.5 text-xs font-medium rounded-lg bg-red-600 text-white hover:bg-red-700 cursor-pointer"
                      >
                        Confirm Reset
                      </button>
                      <button
                        type="button"
                        onClick={() => setConfirmResetSettings(false)}
                        className="text-xs font-medium cursor-pointer"
                      >
                        Cancel
                      </button>
                    </div>
                  ) : (
                    <button
                      type="button"
                      onClick={() => setConfirmResetSettings(true)}
                      className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium rounded-lg border border-slate-300 dark:border-slate-700 hover:bg-slate-100 dark:hover:bg-slate-800 cursor-pointer"
                    >
                      <RotateCcw className="w-3.5 h-3.5" />
                      <span>Reset Defaults</span>
                    </button>
                  )}
                </div>

                <div className="py-4 space-y-1">
                  <div className="text-sm font-medium">About Osei Browser</div>
                  <p className={`text-xs leading-relaxed ${subtleText}`}>
                    Version 1.0.0 · Package <span className="font-mono">com.osei.browser</span> · Shortcuts: Ctrl/Cmd+L address bar, Ctrl/Cmd+T new tab, Ctrl/Cmd+Shift+N private tab, Ctrl/Cmd+W close tab.
                  </p>
                </div>
              </div>
            </div>
          ) : isHome ? (
            /* Home Screen */
            <div className="relative flex-1 flex flex-col items-center justify-center px-5 py-10 overflow-hidden">
              {!isIncognito && resolveWallpaperUrl(settings.customThemeWallpaper) && (
                <>
                  <img
                    src={resolveWallpaperUrl(settings.customThemeWallpaper)}
                    alt=""
                    aria-hidden="true"
                    className="absolute inset-0 w-full h-full object-cover pointer-events-none select-none"
                  />
                  <div
                    aria-hidden="true"
                    className="absolute inset-0 bg-white/80 dark:bg-slate-950/75 backdrop-blur-[2px] pointer-events-none"
                  />
                </>
              )}
              <div className="relative z-10 w-full max-w-2xl space-y-8">
                <div className="flex flex-col items-center text-center space-y-3">
                  <OseiLogo size={68} incognito={isIncognito} />
                  <h1 className="text-2xl sm:text-3xl font-semibold tracking-tight">
                    {isIncognito ? 'Private Browsing' : 'Osei Browser'}
                  </h1>
                  {isIncognito && (
                    <p className="text-xs sm:text-sm text-slate-400 max-w-md leading-relaxed">
                      Private tabs do not save browsing history or bookmarks in this browser. Websites, local networks, and your internet provider may still see your activity.
                    </p>
                  )}
                </div>

                <form
                  onSubmit={(e) => {
                    e.preventDefault();
                    navigateActiveTab(homeQuery);
                    setHomeQuery('');
                  }}
                  className="space-y-2.5"
                >
                  <div
                    className={`flex items-center gap-2.5 h-12 pl-5 pr-2 rounded-full border transition-colors ${
                      isIncognito
                        ? 'bg-slate-900 border-slate-700 focus-within:border-blue-400'
                        : 'bg-slate-50 dark:bg-slate-950 border-slate-300 dark:border-slate-700 focus-within:border-blue-600'
                    }`}
                  >
                    <Search className={`w-4 h-4 shrink-0 ${subtleText}`} />
                    <input
                      type="text"
                      value={homeQuery}
                      onChange={(e) => setHomeQuery(e.target.value)}
                      placeholder={`Search with ${currentSearchEngine.name} or enter website URL`}
                      className="w-full min-w-0 bg-transparent text-sm focus:outline-none placeholder:text-slate-400"
                    />
                    <button
                      type="button"
                      onClick={voice.start}
                      aria-label="Voice search"
                      title="Voice search"
                      className={`w-8 h-8 rounded-full flex items-center justify-center shrink-0 cursor-pointer transition-colors ${
                        voice.listening
                          ? 'bg-red-600 text-white'
                          : isIncognito
                            ? 'hover:bg-slate-800 text-slate-300'
                            : 'hover:bg-slate-200/80 dark:hover:bg-slate-800 text-slate-600 dark:text-slate-300'
                      }`}
                    >
                      <Mic className="w-4 h-4" />
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        const q = homeQuery.trim();
                        if (q) {
                          setHomeQuery('');
                          void askAiMode(q);
                        } else {
                          setOverlay('ai');
                        }
                      }}
                      className={`inline-flex items-center gap-1.5 h-8 px-3 rounded-full text-xs font-medium shrink-0 cursor-pointer transition-colors ${
                        isIncognito
                          ? 'bg-slate-800 hover:bg-slate-700 text-blue-300'
                          : 'bg-blue-50 dark:bg-blue-950/70 hover:bg-blue-100 dark:hover:bg-blue-900/70 text-blue-700 dark:text-blue-300'
                      }`}
                    >
                      <Sparkles className="w-3.5 h-3.5" />
                      <span>AI Mode</span>
                    </button>
                  </div>
                  <div className="flex items-center justify-end gap-2 px-2">
                    <label htmlFor="home-search-engine" className={`text-xs ${subtleText}`}>
                      Search engine
                    </label>
                    <select
                      id="home-search-engine"
                      value={settings.searchEngine}
                      onChange={(e) => onUpdateSettings({ searchEngine: e.target.value as BrowserSettings['searchEngine'] })}
                      className={`text-xs font-medium rounded-md px-2 py-1 border bg-transparent cursor-pointer ${
                        isIncognito ? 'border-slate-700 text-slate-200' : 'border-slate-200 dark:border-slate-700'
                      }`}
                    >
                      {SEARCH_ENGINES.map((engine) => (
                        <option
                          key={engine.id}
                          value={engine.id}
                          className="text-slate-900 bg-white"
                        >
                          {engine.name}
                        </option>
                      ))}
                    </select>
                  </div>
                </form>

                {!isIncognito && (
                  <>
                    <div className="space-y-3">
                      <div className="flex items-center justify-between">
                        <h2 className="text-sm font-semibold">Quick Shortcuts</h2>
                        <button
                          type="button"
                          onClick={() => setShowAddShortcut((v) => !v)}
                          className="text-xs font-medium text-blue-700 dark:text-blue-400 hover:underline cursor-pointer"
                        >
                          {showAddShortcut ? 'Cancel' : 'Add Shortcut'}
                        </button>
                      </div>

                      {showAddShortcut && (
                        <form onSubmit={handleShortcutSubmit} className="grid grid-cols-1 sm:grid-cols-12 gap-2 pb-2">
                          <input
                            type="text"
                            value={newScTitle}
                            onChange={(e) => setNewScTitle(e.target.value)}
                            placeholder="Label"
                            className="sm:col-span-4 px-3 py-2 text-xs rounded-lg border border-slate-300 dark:border-slate-700 bg-transparent"
                          />
                          <input
                            type="text"
                            value={newScUrl}
                            onChange={(e) => setNewScUrl(e.target.value)}
                            placeholder="https://example.com"
                            className="sm:col-span-6 px-3 py-2 text-xs rounded-lg border border-slate-300 dark:border-slate-700 bg-transparent font-mono"
                          />
                          <button
                            type="submit"
                            className="sm:col-span-2 px-3 py-2 text-xs font-medium rounded-lg bg-blue-700 text-white hover:bg-blue-800 cursor-pointer"
                          >
                            Save
                          </button>
                        </form>
                      )}

                      <div className="grid grid-cols-4 sm:grid-cols-4 md:grid-cols-8 gap-3">
                        {shortcuts.map((sc) => (
                          <div key={sc.id} className="group relative flex flex-col items-center gap-1.5">
                            <button
                              type="button"
                              onClick={() => navigateActiveTab(sc.url)}
                              className="w-12 h-12 rounded-full bg-blue-50 dark:bg-blue-950/70 text-blue-800 dark:text-blue-200 font-semibold text-base flex items-center justify-center hover:bg-blue-100 dark:hover:bg-blue-900/80 transition-colors cursor-pointer"
                            >
                              {sc.monogram}
                            </button>
                            <span className="text-xs truncate w-full text-center text-slate-700 dark:text-slate-300">
                              {sc.title}
                            </span>
                            <button
                              type="button"
                              aria-label={`Remove ${sc.title}`}
                              onClick={() => onDeleteShortcut(sc.id)}
                              className="opacity-0 group-hover:opacity-100 focus:opacity-100 absolute -top-1 -right-0.5 w-5 h-5 rounded-full bg-slate-200 dark:bg-slate-700 text-slate-700 dark:text-slate-200 flex items-center justify-center transition-opacity cursor-pointer"
                            >
                              <X className="w-3 h-3" />
                            </button>
                          </div>
                        ))}
                      </div>
                    </div>

                    {history.length > 0 && (
                      <div className="space-y-2 pt-2">
                        <div className="flex items-center justify-between">
                          <h2 className="text-sm font-semibold">Recently Visited</h2>
                          <button
                            type="button"
                            onClick={() => setOverlay('history')}
                            className="text-xs font-medium text-blue-700 dark:text-blue-400 hover:underline cursor-pointer"
                          >
                            View all
                          </button>
                        </div>
                        <div className="divide-y divide-slate-200 dark:divide-slate-800 border-t border-b border-slate-200 dark:border-slate-800">
                          {history.slice(0, 5).map((item) => (
                            <button
                              key={item.id}
                              type="button"
                              onClick={() => navigateActiveTab(item.url)}
                              className="w-full py-2.5 flex items-center justify-between gap-3 text-left hover:bg-slate-50 dark:hover:bg-slate-800/40 px-1 cursor-pointer"
                            >
                              <span className="text-sm font-medium truncate">{item.title}</span>
                              <span className={`text-xs font-mono truncate shrink-0 max-w-[45%] ${subtleText}`}>
                                {extractHost(item.url)}
                              </span>
                            </button>
                          ))}
                        </div>
                      </div>
                    )}
                  </>
                )}
              </div>
            </div>
          ) : (
            <LiveWebView
              url={activeTab.url}
              page={currentPage}
              loading={loadingPage}
              isIncognito={isIncognito}
              wideLayout={settings.wideReaderLayout}
              onNavigate={navigateActiveTab}
              onRetry={() => {
                void inspectUrl(activeTab.url);
                void fetchLivePage(activeTab.url, activeTab.id, activeTab.isDesktopMode);
              }}
              onGoHome={goHome}
            />
          )}
        </div>

        {/* Mobile Bottom Toolbar */}
        <div className={`flex items-center justify-around px-2 h-13 border-t ${barSurface} ${deviceFrame === 'phone' ? '' : 'sm:hidden'}`}>
          <button
            type="button"
            onClick={() => goHistoryStep(-1)}
            disabled={activeTab.historyIndex <= 0}
            aria-label="Back"
            className="p-2.5 disabled:opacity-35 cursor-pointer"
          >
            <ArrowLeft className="w-5 h-5" />
          </button>
          <button
            type="button"
            onClick={() => goHistoryStep(1)}
            disabled={activeTab.historyIndex >= activeTab.historyStack.length - 1}
            aria-label="Forward"
            className="p-2.5 disabled:opacity-35 cursor-pointer"
          >
            <ArrowRight className="w-5 h-5" />
          </button>
          <button type="button" onClick={goHome} aria-label="Home" className="p-2.5 cursor-pointer">
            <Home className="w-5 h-5" />
          </button>
          <button
            type="button"
            onClick={() => setOverlay(overlay === 'tabs' ? 'none' : 'tabs')}
            aria-label="Tabs"
            className="w-7 h-7 rounded border border-current text-xs font-semibold tabular-nums flex items-center justify-center cursor-pointer"
          >
            {tabs.length}
          </button>
          <button
            type="button"
            onClick={() => setOverlay(overlay === 'settings' ? 'none' : 'settings')}
            aria-label="Settings"
            className="p-2.5 cursor-pointer"
          >
            <Settings className="w-5 h-5" />
          </button>
        </div>
      </div>
    </div>
  );
}

function MenuButton({
  icon: Icon,
  label,
  count,
  onClick,
}: {
  icon: typeof Plus;
  label: string;
  count?: number;
  onClick: () => void;
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      className="w-full px-3.5 py-2 flex items-center justify-between gap-2 hover:bg-slate-100 dark:hover:bg-slate-800 transition-colors cursor-pointer"
    >
      <span className="flex items-center gap-2.5">
        <Icon className="w-4 h-4 opacity-70" />
        <span>{label}</span>
      </span>
      {typeof count === 'number' && (
        <span className="text-xs text-slate-400 tabular-nums">{count}</span>
      )}
    </button>
  );
}

function SettingRow({
  label,
  description,
  children,
}: {
  label: string;
  description: string;
  children: React.ReactNode;
}) {
  return (
    <div className="py-4 flex flex-wrap items-center justify-between gap-3">
      <div>
        <div className="text-sm font-medium">{label}</div>
        <div className="text-xs text-slate-500 dark:text-slate-400">{description}</div>
      </div>
      {children}
    </div>
  );
}

function ToggleRow({
  label,
  description,
  checked,
  onChange,
}: {
  label: string;
  description: string;
  checked: boolean;
  onChange: (value: boolean) => void;
}) {
  return (
    <div className="py-4 flex items-center justify-between gap-4">
      <div>
        <div className="text-sm font-medium">{label}</div>
        <div className="text-xs text-slate-500 dark:text-slate-400">{description}</div>
      </div>
      <button
        type="button"
        role="switch"
        aria-checked={checked}
        onClick={() => onChange(!checked)}
        className={`relative w-10 h-6 rounded-full transition-colors shrink-0 cursor-pointer ${
          checked ? 'bg-blue-700' : 'bg-slate-300 dark:bg-slate-700'
        }`}
      >
        <span
          className={`absolute top-1 left-1 w-4 h-4 rounded-full bg-white transition-transform ${
            checked ? 'translate-x-4' : 'translate-x-0'
          }`}
        />
      </button>
    </div>
  );
}
