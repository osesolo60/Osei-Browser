import {
  collection,
  deleteDoc,
  doc,
  getDoc,
  getDocs,
  limit,
  orderBy,
  query,
  serverTimestamp,
  setDoc,
  updateDoc,
  where,
  writeBatch,
  type Timestamp,
} from 'firebase/firestore';
import type { User } from 'firebase/auth';
import { db, handleFirestoreError, OperationType } from '../firebase';
import type { BookmarkItem, BrowserSettings, HistoryItem, SearchEngineId } from '../types';
import { AUTH_LIMITS, HTTP_URL_PATTERN, sanitizeDocId } from '../utils/authValidation';

export interface UserProfileRecord {
  uid: string;
  displayName: string;
  email: string;
  photoURL: string;
  bio: string;
  preferredSearchEngine: SearchEngineId;
  syncEnabled: boolean;
  createdAt?: number;
  updatedAt?: number;
}

const VALID_SEARCH_ENGINES = new Set<SearchEngineId>([
  'duckduckgo',
  'google',
  'brave',
  'bing',
  'startpage',
]);

function toMillis(val: unknown): number | undefined {
  if (val && typeof val === 'object' && 'toMillis' in val && typeof (val as Timestamp).toMillis === 'function') {
    return (val as Timestamp).toMillis();
  }
  return undefined;
}

function getProfilePath(uid: string): string {
  return `users/${uid}/private/profile`;
}

export async function loadUserProfile(uid: string): Promise<UserProfileRecord | null> {
  if (!db) return null;
  const path = getProfilePath(uid);
  try {
    const snap = await getDoc(doc(db, 'users', uid, 'private', 'profile'));
    if (!snap.exists()) return null;
    const data = snap.data();
    return {
      uid: String(data.uid ?? uid),
      displayName: String(data.displayName ?? ''),
      email: String(data.email ?? ''),
      photoURL: String(data.photoURL ?? ''),
      bio: String(data.bio ?? ''),
      preferredSearchEngine: VALID_SEARCH_ENGINES.has(data.preferredSearchEngine)
        ? (data.preferredSearchEngine as SearchEngineId)
        : 'duckduckgo',
      syncEnabled: Boolean(data.syncEnabled),
      createdAt: toMillis(data.createdAt),
      updatedAt: toMillis(data.updatedAt),
    };
  } catch (error) {
    handleFirestoreError(error, OperationType.GET, path);
  }
}

export async function ensureUserProfile(
  user: User,
  fallbackDisplayName?: string
): Promise<UserProfileRecord | null> {
  if (!db) return null;
  const existing = await loadUserProfile(user.uid);
  if (existing) return existing;

  const path = getProfilePath(user.uid);
  const safeName = (
    fallbackDisplayName?.trim() ||
    user.displayName?.trim() ||
    user.email?.split('@')[0] ||
    'Osei User'
  ).slice(0, AUTH_LIMITS.MAX_NAME_LENGTH);
  const safeEmail = (user.email ?? '').trim().slice(0, AUTH_LIMITS.MAX_EMAIL_LENGTH);
  const safePhoto = (user.photoURL ?? '').trim().slice(0, AUTH_LIMITS.MAX_PHOTO_URL_LENGTH);

  try {
    await setDoc(doc(db, 'users', user.uid, 'private', 'profile'), {
      uid: user.uid,
      displayName: safeName,
      email: safeEmail,
      photoURL: safePhoto,
      bio: '',
      preferredSearchEngine: 'duckduckgo',
      syncEnabled: true,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    return {
      uid: user.uid,
      displayName: safeName,
      email: safeEmail,
      photoURL: safePhoto,
      bio: '',
      preferredSearchEngine: 'duckduckgo',
      syncEnabled: true,
      createdAt: Date.now(),
      updatedAt: Date.now(),
    };
  } catch (error) {
    handleFirestoreError(error, OperationType.CREATE, path);
  }
}

export async function updateUserProfileRecord(
  uid: string,
  patch: {
    displayName: string;
    email: string;
    photoURL?: string;
    bio?: string;
    preferredSearchEngine: SearchEngineId;
    syncEnabled: boolean;
  }
): Promise<void> {
  if (!db) return;
  const path = getProfilePath(uid);
  try {
    await updateDoc(doc(db, 'users', uid, 'private', 'profile'), {
      displayName: patch.displayName.trim().slice(0, AUTH_LIMITS.MAX_NAME_LENGTH),
      email: patch.email.trim().slice(0, AUTH_LIMITS.MAX_EMAIL_LENGTH),
      photoURL: (patch.photoURL ?? '').trim().slice(0, AUTH_LIMITS.MAX_PHOTO_URL_LENGTH),
      bio: (patch.bio ?? '').trim().slice(0, AUTH_LIMITS.MAX_BIO_LENGTH),
      preferredSearchEngine: VALID_SEARCH_ENGINES.has(patch.preferredSearchEngine)
        ? patch.preferredSearchEngine
        : 'duckduckgo',
      syncEnabled: Boolean(patch.syncEnabled),
      updatedAt: serverTimestamp(),
    });
  } catch (error) {
    handleFirestoreError(error, OperationType.UPDATE, path);
  }
}

export async function loadSyncedBookmarks(uid: string): Promise<BookmarkItem[]> {
  if (!db) return [];
  const path = `users/${uid}/bookmarks`;
  try {
    const q = query(
      collection(db, 'users', uid, 'bookmarks'),
      where('ownerId', '==', uid),
      orderBy('createdAt', 'desc'),
      limit(200)
    );
    const snap = await getDocs(q);
    return snap.docs.map((d) => {
      const data = d.data();
      return {
        id: d.id,
        title: String(data.title ?? ''),
        url: String(data.url ?? ''),
        folder: String(data.folder ?? 'General'),
        createdAt: toMillis(data.createdAt) ?? Date.now(),
      };
    });
  } catch (error) {
    handleFirestoreError(error, OperationType.LIST, path);
  }
}

export async function saveSyncedBookmark(
  uid: string,
  bookmark: BookmarkItem,
  isNew: boolean
): Promise<void> {
  if (!db) return;
  const safeId = sanitizeDocId(bookmark.id);
  const url = bookmark.url.trim().slice(0, AUTH_LIMITS.MAX_URL_LENGTH);
  if (!HTTP_URL_PATTERN.test(url)) return;
  const path = `users/${uid}/bookmarks/${safeId}`;
  const ref = doc(db, 'users', uid, 'bookmarks', safeId);

  try {
    if (isNew) {
      await setDoc(ref, {
        ownerId: uid,
        title: (bookmark.title.trim() || url).slice(0, AUTH_LIMITS.MAX_BOOKMARK_TITLE_LENGTH),
        url,
        folder: (bookmark.folder.trim() || 'General').slice(0, AUTH_LIMITS.MAX_BOOKMARK_FOLDER_LENGTH),
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });
    } else {
      await updateDoc(ref, {
        title: (bookmark.title.trim() || url).slice(0, AUTH_LIMITS.MAX_BOOKMARK_TITLE_LENGTH),
        url,
        folder: (bookmark.folder.trim() || 'General').slice(0, AUTH_LIMITS.MAX_BOOKMARK_FOLDER_LENGTH),
        updatedAt: serverTimestamp(),
      });
    }
  } catch (error) {
    handleFirestoreError(error, isNew ? OperationType.CREATE : OperationType.UPDATE, path);
  }
}

export async function deleteSyncedBookmark(uid: string, bookmarkId: string): Promise<void> {
  if (!db) return;
  const safeId = sanitizeDocId(bookmarkId);
  const path = `users/${uid}/bookmarks/${safeId}`;
  try {
    await deleteDoc(doc(db, 'users', uid, 'bookmarks', safeId));
  } catch (error) {
    handleFirestoreError(error, OperationType.DELETE, path);
  }
}

export async function loadSyncedHistory(uid: string): Promise<HistoryItem[]> {
  if (!db) return [];
  const path = `users/${uid}/history`;
  try {
    const q = query(
      collection(db, 'users', uid, 'history'),
      where('ownerId', '==', uid),
      orderBy('visitedAt', 'desc'),
      limit(100)
    );
    const snap = await getDocs(q);
    return snap.docs.map((d) => {
      const data = d.data();
      return {
        id: d.id,
        title: String(data.title ?? ''),
        url: String(data.url ?? ''),
        visitedAt: toMillis(data.visitedAt) ?? Date.now(),
      };
    });
  } catch (error) {
    handleFirestoreError(error, OperationType.LIST, path);
  }
}

export async function saveSyncedHistoryItem(uid: string, item: HistoryItem): Promise<void> {
  if (!db) return;
  const safeId = sanitizeDocId(item.id);
  const url = item.url.trim().slice(0, AUTH_LIMITS.MAX_URL_LENGTH);
  if (!HTTP_URL_PATTERN.test(url)) return;
  const path = `users/${uid}/history/${safeId}`;
  try {
    await setDoc(doc(db, 'users', uid, 'history', safeId), {
      ownerId: uid,
      title: (item.title.trim() || url).slice(0, AUTH_LIMITS.MAX_HISTORY_TITLE_LENGTH),
      url,
      visitedAt: serverTimestamp(),
    });
  } catch (error) {
    handleFirestoreError(error, OperationType.CREATE, path);
  }
}

export async function deleteSyncedHistoryItem(uid: string, historyId: string): Promise<void> {
  if (!db) return;
  const safeId = sanitizeDocId(historyId);
  const path = `users/${uid}/history/${safeId}`;
  try {
    await deleteDoc(doc(db, 'users', uid, 'history', safeId));
  } catch (error) {
    handleFirestoreError(error, OperationType.DELETE, path);
  }
}

export async function clearSyncedHistory(uid: string): Promise<void> {
  if (!db) return;
  const path = `users/${uid}/history`;
  try {
    const q = query(
      collection(db, 'users', uid, 'history'),
      where('ownerId', '==', uid),
      limit(200)
    );
    const snap = await getDocs(q);
    if (snap.empty) return;
    const batch = writeBatch(db);
    snap.docs.forEach((d) => batch.delete(d.ref));
    await batch.commit();
  } catch (error) {
    handleFirestoreError(error, OperationType.DELETE, path);
  }
}

export async function loadUserPreferences(uid: string): Promise<Partial<BrowserSettings> | null> {
  if (!db) return null;
  const path = `users/${uid}/preferences/browser`;
  try {
    const snap = await getDoc(doc(db, 'users', uid, 'preferences', 'browser'));
    if (!snap.exists()) return null;
    const d = snap.data();
    return {
      searchEngine: VALID_SEARCH_ENGINES.has(d.searchEngine) ? d.searchEngine : 'duckduckgo',
      homepageUrl: typeof d.homepageUrl === 'string' ? d.homepageUrl : 'osei://home',
      themeMode: d.themeMode === 'light' || d.themeMode === 'dark' || d.themeMode === 'system' ? d.themeMode : 'system',
      desktopSiteDefault: Boolean(d.desktopSiteDefault),
      showBookmarksBar: Boolean(d.showBookmarksBar),
      wideReaderLayout: Boolean(d.wideReaderLayout),
      autoplayMedia: Boolean(d.autoplayMedia),
      textSizePercent: typeof d.textSizePercent === 'number' ? Math.min(200, Math.max(50, d.textSizePercent)) : 100,
      javascriptEnabled: Boolean(d.javascriptEnabled),
      cookiesEnabled: Boolean(d.cookiesEnabled),
      blockThirdPartyCookies: Boolean(d.blockThirdPartyCookies),
      blockPopups: Boolean(d.blockPopups),
      doNotTrack: Boolean(d.doNotTrack),
      blockTrackers: Boolean(d.blockTrackers),
      httpsUpgradeEnabled: Boolean(d.httpsUpgradeEnabled),
      blockUnsafeDownloads: Boolean(d.blockUnsafeDownloads),
      saveHistory: Boolean(d.saveHistory),
    };
  } catch (error) {
    handleFirestoreError(error, OperationType.GET, path);
  }
}

export async function saveUserPreferences(uid: string, settings: BrowserSettings): Promise<void> {
  if (!db) return;
  const path = `users/${uid}/preferences/browser`;
  try {
    await setDoc(doc(db, 'users', uid, 'preferences', 'browser'), {
      ownerId: uid,
      searchEngine: VALID_SEARCH_ENGINES.has(settings.searchEngine) ? settings.searchEngine : 'duckduckgo',
      homepageUrl: (settings.homepageUrl || 'osei://home').slice(0, 500),
      themeMode: settings.themeMode,
      desktopSiteDefault: Boolean(settings.desktopSiteDefault),
      showBookmarksBar: Boolean(settings.showBookmarksBar),
      wideReaderLayout: Boolean(settings.wideReaderLayout),
      autoplayMedia: Boolean(settings.autoplayMedia),
      textSizePercent: Math.min(200, Math.max(50, Number(settings.textSizePercent) || 100)),
      javascriptEnabled: Boolean(settings.javascriptEnabled),
      cookiesEnabled: Boolean(settings.cookiesEnabled),
      blockThirdPartyCookies: Boolean(settings.blockThirdPartyCookies),
      blockPopups: Boolean(settings.blockPopups),
      doNotTrack: Boolean(settings.doNotTrack),
      blockTrackers: Boolean(settings.blockTrackers),
      httpsUpgradeEnabled: Boolean(settings.httpsUpgradeEnabled),
      blockUnsafeDownloads: Boolean(settings.blockUnsafeDownloads),
      saveHistory: Boolean(settings.saveHistory),
      updatedAt: serverTimestamp(),
    });
  } catch (error) {
    handleFirestoreError(error, OperationType.WRITE, path);
  }
}

export async function deleteAllUserFirestoreData(
  uid: string,
  includeVerifiedCollections: boolean
): Promise<void> {
  if (!db) return;

  if (includeVerifiedCollections) {
    try {
      const bmSnap = await getDocs(
        query(collection(db, 'users', uid, 'bookmarks'), where('ownerId', '==', uid), limit(200))
      );
      if (!bmSnap.empty) {
        const batch = writeBatch(db);
        bmSnap.docs.forEach((d) => batch.delete(d.ref));
        await batch.commit();
      }
    } catch (error) {
      handleFirestoreError(error, OperationType.DELETE, `users/${uid}/bookmarks`);
    }

    try {
      const hSnap = await getDocs(
        query(collection(db, 'users', uid, 'history'), where('ownerId', '==', uid), limit(200))
      );
      if (!hSnap.empty) {
        const batch = writeBatch(db);
        hSnap.docs.forEach((d) => batch.delete(d.ref));
        await batch.commit();
      }
    } catch (error) {
      handleFirestoreError(error, OperationType.DELETE, `users/${uid}/history`);
    }

    try {
      await deleteDoc(doc(db, 'users', uid, 'preferences', 'browser'));
    } catch {
      // Ignore if preferences document does not exist
    }
  }

  try {
    await deleteDoc(doc(db, 'users', uid, 'private', 'profile'));
  } catch (error) {
    handleFirestoreError(error, OperationType.DELETE, getProfilePath(uid));
  }
}
