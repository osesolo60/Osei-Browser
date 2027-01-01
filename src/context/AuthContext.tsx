import { createContext, useCallback, useContext, useEffect, useState, type ReactNode } from 'react';
import {
  createUserWithEmailAndPassword,
  deleteUser,
  EmailAuthProvider,
  getIdToken,
  GoogleAuthProvider,
  onAuthStateChanged,
  reauthenticateWithCredential,
  reauthenticateWithPopup,
  reload,
  sendEmailVerification,
  sendPasswordResetEmail,
  signInWithEmailAndPassword,
  signInWithPopup,
  signOut,
  updatePassword,
  updateProfile,
  type User,
} from 'firebase/auth';
import {
  auth,
  isFirebaseConfigured,
  testConnection,
  type BackendConnectionStatus,
} from '../firebase';
import type { SearchEngineId } from '../types';
import {
  deleteAllUserFirestoreData,
  ensureUserProfile,
  loadUserProfile,
  updateUserProfileRecord,
  type UserProfileRecord,
} from '../services/userDataService';

export interface AuthContextValue {
  user: User | null;
  profile: UserProfileRecord | null;
  authReady: boolean;
  profileLoading: boolean;
  backendStatus: BackendConnectionStatus;
  backendError: string | null;
  isConfigured: boolean;
  hasPasswordProvider: boolean;
  registerWithEmail: (name: string, email: string, password: string) => Promise<{ verificationSent: boolean }>;
  signInWithEmail: (email: string, password: string) => Promise<void>;
  signInWithGoogle: () => Promise<void>;
  resendVerificationEmail: () => Promise<void>;
  refreshVerificationStatus: () => Promise<boolean>;
  sendPasswordReset: (email: string) => Promise<void>;
  updateAccountProfile: (patch: {
    displayName: string;
    bio?: string;
    preferredSearchEngine: SearchEngineId;
    syncEnabled: boolean;
  }) => Promise<void>;
  changeAccountPassword: (currentPassword: string, newPassword: string) => Promise<void>;
  deleteAccount: (currentPassword?: string) => Promise<void>;
  signOutAccount: () => Promise<void>;
  refreshProfile: () => Promise<void>;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<User | null>(null);
  const [profile, setProfile] = useState<UserProfileRecord | null>(null);
  const [authReady, setAuthReady] = useState(!isFirebaseConfigured);
  const [profileLoading, setProfileLoading] = useState(false);
  const [backendStatus, setBackendStatus] = useState<BackendConnectionStatus>(
    isFirebaseConfigured ? 'checking' : 'unconfigured'
  );
  const [backendError, setBackendError] = useState<string | null>(
    isFirebaseConfigured
      ? null
      : 'Firebase backend is not connected. Complete Firebase setup to enable user accounts and cloud sync.'
  );

  useEffect(() => {
    let active = true;
    void testConnection().then((res) => {
      if (!active) return;
      setBackendStatus(res.status);
      setBackendError(res.error ?? null);
    });
    return () => {
      active = false;
    };
  }, []);

  const fetchOrCreateProfile = useCallback(async (firebaseUser: User, fallbackName?: string) => {
    setProfileLoading(true);
    try {
      const loaded = await ensureUserProfile(firebaseUser, fallbackName);
      setProfile(loaded);
    } catch {
      // Do not break auth state if profile fetch fails temporarily; keep surface clean.
    } finally {
      setProfileLoading(false);
    }
  }, []);

  useEffect(() => {
    if (!auth) {
      setAuthReady(true);
      return;
    }

    const unsubscribe = onAuthStateChanged(auth, (firebaseUser) => {
      setUser(firebaseUser);
      setAuthReady(true);
      if (firebaseUser) {
        void fetchOrCreateProfile(firebaseUser);
      } else {
        setProfile(null);
        setProfileLoading(false);
      }
    });

    return unsubscribe;
  }, [fetchOrCreateProfile]);

  const requireAuth = () => {
    if (!auth || !isFirebaseConfigured) {
      throw new Error(
        'Firebase backend is not connected. Configure Firebase before signing in or creating an account.'
      );
    }
    return auth;
  };

  const registerWithEmail = async (name: string, email: string, password: string) => {
    const activeAuth = requireAuth();
    const credential = await createUserWithEmailAndPassword(activeAuth, email.trim(), password);
    const trimmedName = name.trim();
    if (trimmedName) {
      await updateProfile(credential.user, { displayName: trimmedName });
    }
    let verificationSent = false;
    try {
      await sendEmailVerification(credential.user);
      verificationSent = true;
    } catch {
      verificationSent = false;
    }
    await fetchOrCreateProfile(credential.user, trimmedName);
    setUser(credential.user);
    return { verificationSent };
  };

  const signInWithEmail = async (email: string, password: string) => {
    const activeAuth = requireAuth();
    const credential = await signInWithEmailAndPassword(activeAuth, email.trim(), password);
    await fetchOrCreateProfile(credential.user);
    setUser(credential.user);
  };

  const signInWithGoogle = async () => {
    const activeAuth = requireAuth();
    const provider = new GoogleAuthProvider();
    provider.setCustomParameters({ prompt: 'select_account' });
    const credential = await signInWithPopup(activeAuth, provider);
    await fetchOrCreateProfile(credential.user);
    setUser(credential.user);
  };

  const resendVerificationEmail = async () => {
    const activeAuth = requireAuth();
    if (!activeAuth.currentUser) {
      throw new Error('Sign in first to send a verification email.');
    }
    await sendEmailVerification(activeAuth.currentUser);
  };

  const refreshVerificationStatus = async () => {
    const activeAuth = requireAuth();
    const current = activeAuth.currentUser;
    if (!current) return false;
    await reload(current);
    // Force refresh ID token so Firestore rules immediately see updated email_verified claim
    await getIdToken(current, true);
    setUser(activeAuth.currentUser);
    return Boolean(activeAuth.currentUser?.emailVerified);
  };

  const sendPasswordReset = async (email: string) => {
    const activeAuth = requireAuth();
    await sendPasswordResetEmail(activeAuth, email.trim());
  };

  const updateAccountProfile = async (patch: {
    displayName: string;
    bio?: string;
    preferredSearchEngine: SearchEngineId;
    syncEnabled: boolean;
  }) => {
    const activeAuth = requireAuth();
    const current = activeAuth.currentUser;
    if (!current) {
      throw new Error('You must be signed in to update your profile.');
    }
    const cleanName = patch.displayName.trim();
    if (cleanName && cleanName !== current.displayName) {
      await updateProfile(current, { displayName: cleanName });
    }
    await updateUserProfileRecord(current.uid, {
      displayName: cleanName || current.displayName || 'Osei User',
      email: current.email ?? '',
      photoURL: current.photoURL ?? '',
      bio: patch.bio ?? profile?.bio ?? '',
      preferredSearchEngine: patch.preferredSearchEngine,
      syncEnabled: patch.syncEnabled,
    });
    const refreshed = await loadUserProfile(current.uid);
    if (refreshed) setProfile(refreshed);
  };

  const changeAccountPassword = async (currentPassword: string, newPassword: string) => {
    const activeAuth = requireAuth();
    const current = activeAuth.currentUser;
    if (!current || !current.email) {
      throw new Error('You must be signed in with an email account to change your password.');
    }
    const cred = EmailAuthProvider.credential(current.email, currentPassword);
    await reauthenticateWithCredential(current, cred);
    await updatePassword(current, newPassword);
  };

  const deleteAccount = async (currentPassword?: string) => {
    const activeAuth = requireAuth();
    const current = activeAuth.currentUser;
    if (!current) {
      throw new Error('No signed-in account to delete.');
    }
    const usesPassword = current.providerData.some((p) => p.providerId === 'password');
    if (usesPassword && current.email) {
      if (!currentPassword) {
        throw new Error('Enter your current password to confirm account deletion.');
      }
      const cred = EmailAuthProvider.credential(current.email, currentPassword);
      await reauthenticateWithCredential(current, cred);
    } else if (current.providerData.some((p) => p.providerId === 'google.com')) {
      await reauthenticateWithPopup(current, new GoogleAuthProvider());
    }

    await deleteAllUserFirestoreData(current.uid, Boolean(current.emailVerified));
    await deleteUser(current);
    setProfile(null);
    setUser(null);
  };

  const signOutAccount = async () => {
    if (!auth) return;
    await signOut(auth);
    setProfile(null);
    setUser(null);
  };

  const refreshProfile = async () => {
    if (!auth?.currentUser) return;
    const loaded = await loadUserProfile(auth.currentUser.uid);
    if (loaded) setProfile(loaded);
  };

  const hasPasswordProvider = Boolean(
    user?.providerData.some((p) => p.providerId === 'password')
  );

  return (
    <AuthContext.Provider
      value={{
        user,
        profile,
        authReady,
        profileLoading,
        backendStatus,
        backendError,
        isConfigured: isFirebaseConfigured,
        hasPasswordProvider,
        registerWithEmail,
        signInWithEmail,
        signInWithGoogle,
        resendVerificationEmail,
        refreshVerificationStatus,
        sendPasswordReset,
        updateAccountProfile,
        changeAccountPassword,
        deleteAccount,
        signOutAccount,
        refreshProfile,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) {
    throw new Error('useAuth must be used inside an AuthProvider.');
  }
  return ctx;
}
