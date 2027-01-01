import { FormEvent, useEffect, useState } from 'react';
import {
  AlertCircle,
  CheckCircle2,
  Copy,
  KeyRound,
  Loader2,
  LogOut,
  Mail,
  RefreshCw,
  ShieldCheck,
  Trash2,
  UserCircle2,
} from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { SEARCH_ENGINES, type SearchEngineId } from '../types';
import {
  AUTH_LIMITS,
  evaluatePasswordStrength,
  mapAuthError,
  validateDisplayName,
  validateNewPassword,
} from '../utils/authValidation';
import type { AuthScreenMode } from './AuthModal';

interface AccountPanelProps {
  onOpenAuth: (mode: AuthScreenMode) => void;
  onBackToBrowser?: () => void;
  onSearchEngineSynced?: (engine: SearchEngineId) => void;
}

export function AccountPanel({
  onOpenAuth,
  onBackToBrowser,
  onSearchEngineSynced,
}: AccountPanelProps) {
  const {
    user,
    profile,
    authReady,
    profileLoading,
    backendStatus,
    backendError,
    isConfigured,
    hasPasswordProvider,
    resendVerificationEmail,
    refreshVerificationStatus,
    sendPasswordReset,
    updateAccountProfile,
    changeAccountPassword,
    deleteAccount,
    signOutAccount,
  } = useAuth();

  const [displayName, setDisplayName] = useState('');
  const [bio, setBio] = useState('');
  const [preferredEngine, setPreferredEngine] = useState<SearchEngineId>('duckduckgo');
  const [syncEnabled, setSyncEnabled] = useState(true);
  const [savingProfile, setSavingProfile] = useState(false);
  const [profileNotice, setProfileNotice] = useState<{ type: 'ok' | 'err'; text: string } | null>(null);

  const [verifyBusy, setVerifyBusy] = useState(false);
  const [verifyNotice, setVerifyNotice] = useState<{ type: 'ok' | 'err'; text: string } | null>(null);

  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmNewPassword, setConfirmNewPassword] = useState('');
  const [pwBusy, setPwBusy] = useState(false);
  const [pwNotice, setPwNotice] = useState<{ type: 'ok' | 'err'; text: string } | null>(null);

  const [showDeleteConfirm, setShowDeleteConfirm] = useState(false);
  const [deletePassword, setDeletePassword] = useState('');
  const [deleteBusy, setDeleteBusy] = useState(false);
  const [deleteError, setDeleteError] = useState<string | null>(null);

  const [signingOut, setSigningOut] = useState(false);
  const [copiedUid, setCopiedUid] = useState(false);

  useEffect(() => {
    if (profile) {
      setDisplayName(profile.displayName || user?.displayName || '');
      setBio(profile.bio || '');
      setPreferredEngine(profile.preferredSearchEngine || 'duckduckgo');
      setSyncEnabled(profile.syncEnabled);
    } else if (user) {
      setDisplayName(user.displayName || user.email?.split('@')[0] || '');
    }
  }, [profile, user]);

  const strength = evaluatePasswordStrength(newPassword);

  const handleSaveProfile = async (e: FormEvent) => {
    e.preventDefault();
    setProfileNotice(null);
    const nameErr = validateDisplayName(displayName);
    if (nameErr) {
      setProfileNotice({ type: 'err', text: nameErr });
      return;
    }
    if (bio.trim().length > AUTH_LIMITS.MAX_BIO_LENGTH) {
      setProfileNotice({
        type: 'err',
        text: `Bio must be ${AUTH_LIMITS.MAX_BIO_LENGTH} characters or fewer.`,
      });
      return;
    }

    setSavingProfile(true);
    try {
      await updateAccountProfile({
        displayName,
        bio,
        preferredSearchEngine: preferredEngine,
        syncEnabled,
      });
      onSearchEngineSynced?.(preferredEngine);
      setProfileNotice({ type: 'ok', text: 'Profile and preferences saved.' });
    } catch (err) {
      setProfileNotice({ type: 'err', text: mapAuthError(err).message });
    } finally {
      setSavingProfile(false);
    }
  };

  const handleResendVerification = async () => {
    setVerifyNotice(null);
    setVerifyBusy(true);
    try {
      await resendVerificationEmail();
      setVerifyNotice({
        type: 'ok',
        text: `Verification email sent to ${user?.email}. Click the link in your inbox, then tap "Refresh status".`,
      });
    } catch (err) {
      setVerifyNotice({ type: 'err', text: mapAuthError(err).message });
    } finally {
      setVerifyBusy(false);
    }
  };

  const handleRefreshVerification = async () => {
    setVerifyNotice(null);
    setVerifyBusy(true);
    try {
      const verified = await refreshVerificationStatus();
      setVerifyNotice(
        verified
          ? { type: 'ok', text: 'Email verified! Encrypted cloud sync is now active.' }
          : {
              type: 'err',
              text: 'Your email is not verified yet. Open the verification email in your inbox and click the link first.',
            }
      );
    } catch (err) {
      setVerifyNotice({ type: 'err', text: mapAuthError(err).message });
    } finally {
      setVerifyBusy(false);
    }
  };

  const handleChangePassword = async (e: FormEvent) => {
    e.preventDefault();
    setPwNotice(null);
    if (!currentPassword) {
      setPwNotice({ type: 'err', text: 'Enter your current password.' });
      return;
    }
    const passErr = validateNewPassword(newPassword);
    if (passErr) {
      setPwNotice({ type: 'err', text: passErr });
      return;
    }
    if (newPassword !== confirmNewPassword) {
      setPwNotice({ type: 'err', text: 'New passwords do not match.' });
      return;
    }

    setPwBusy(true);
    try {
      await changeAccountPassword(currentPassword, newPassword);
      setCurrentPassword('');
      setNewPassword('');
      setConfirmNewPassword('');
      setPwNotice({ type: 'ok', text: 'Password updated successfully.' });
    } catch (err) {
      setPwNotice({ type: 'err', text: mapAuthError(err).message });
    } finally {
      setPwBusy(false);
    }
  };

  const handleSendResetFromProfile = async () => {
    if (!user?.email) return;
    setPwNotice(null);
    setPwBusy(true);
    try {
      await sendPasswordReset(user.email);
      setPwNotice({
        type: 'ok',
        text: `Password reset email sent to ${user.email}.`,
      });
    } catch (err) {
      setPwNotice({ type: 'err', text: mapAuthError(err).message });
    } finally {
      setPwBusy(false);
    }
  };

  const handleDeleteAccount = async (e: FormEvent) => {
    e.preventDefault();
    setDeleteError(null);
    setDeleteBusy(true);
    try {
      await deleteAccount(hasPasswordProvider ? deletePassword : undefined);
      setShowDeleteConfirm(false);
      setDeletePassword('');
    } catch (err) {
      setDeleteError(mapAuthError(err).message);
    } finally {
      setDeleteBusy(false);
    }
  };

  const handleSignOut = async () => {
    setSigningOut(true);
    try {
      await signOutAccount();
    } finally {
      setSigningOut(false);
    }
  };

  const copyUid = async () => {
    if (!user?.uid) return;
    try {
      await navigator.clipboard.writeText(user.uid);
      setCopiedUid(true);
      window.setTimeout(() => setCopiedUid(false), 1800);
    } catch {
      // Ignore clipboard failures
    }
  };

  if (!authReady) {
    return (
      <div className="max-w-3xl mx-auto px-4 sm:px-6 py-16 flex items-center justify-center gap-2 text-sm text-slate-500">
        <Loader2 className="w-4 h-4 animate-spin" />
        <span>Checking account session...</span>
      </div>
    );
  }

  if (!user) {
    return (
      <div className="max-w-3xl mx-auto px-4 sm:px-6 py-10 space-y-6">
        <div className="flex items-center justify-between gap-4">
          <div>
            <h1 className="text-2xl font-bold tracking-tight">Account</h1>
            <p className="text-sm text-slate-500 dark:text-slate-400">
              Sign in or create an account to keep your bookmarks, history, and settings separated and synced.
            </p>
          </div>
          {onBackToBrowser && (
            <button
              type="button"
              onClick={onBackToBrowser}
              className="text-xs font-medium text-blue-700 dark:text-blue-400 hover:underline cursor-pointer shrink-0"
            >
              Back to Browser
            </button>
          )}
        </div>

        {(!isConfigured || backendStatus === 'offline' || backendStatus === 'unconfigured') && (
          <div className="flex items-start gap-2.5 rounded-xl border border-amber-300 dark:border-amber-900 bg-amber-50 dark:bg-amber-950/40 p-4 text-sm text-amber-900 dark:text-amber-200">
            <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
            <div>
              {backendError ||
                'Firebase backend is not connected yet. Connect Firebase to enable real registration, sign-in, and cloud sync.'}
            </div>
          </div>
        )}

        <div className="rounded-2xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 p-8 sm:p-10 text-center space-y-6 shadow-xs">
          <div className="w-14 h-14 rounded-2xl bg-blue-50 dark:bg-blue-950/60 text-blue-700 dark:text-blue-400 flex items-center justify-center mx-auto">
            <UserCircle2 className="w-8 h-8" />
          </div>
          <div className="space-y-2 max-w-md mx-auto">
            <h2 className="text-xl font-semibold tracking-tight">One private account for Osei Browser</h2>
            <p className="text-sm text-slate-500 dark:text-slate-400 leading-relaxed">
              Every user’s profile, bookmarks, history, and browser settings live under isolated database rules accessible only to the verified owner.
            </p>
          </div>
          <div className="flex flex-wrap items-center justify-center gap-3">
            <button
              type="button"
              onClick={() => onOpenAuth('signup')}
              className="px-5 py-2.5 rounded-xl bg-blue-700 hover:bg-blue-800 text-white text-sm font-medium transition-colors cursor-pointer"
            >
              Create Account
            </button>
            <button
              type="button"
              onClick={() => onOpenAuth('signin')}
              className="px-5 py-2.5 rounded-xl border border-slate-300 dark:border-slate-700 hover:bg-slate-100 dark:hover:bg-slate-800 text-sm font-medium transition-colors cursor-pointer"
            >
              Sign In
            </button>
          </div>
          <button
            type="button"
            onClick={() => onOpenAuth('forgot')}
            className="text-xs font-medium text-blue-700 dark:text-blue-400 hover:underline cursor-pointer"
          >
            Forgot your password?
          </button>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
          <div className="rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 p-4 space-y-1.5">
            <ShieldCheck className="w-4 h-4 text-blue-700 dark:text-blue-400" />
            <div className="text-sm font-semibold">Zero plain-text passwords</div>
            <p className="text-xs text-slate-500 dark:text-slate-400 leading-relaxed">
              Credentials are managed directly by Firebase Authentication with industry-standard password hashing.
            </p>
          </div>
          <div className="rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 p-4 space-y-1.5">
            <Mail className="w-4 h-4 text-blue-700 dark:text-blue-400" />
            <div className="text-sm font-semibold">Email verification</div>
            <p className="text-xs text-slate-500 dark:text-slate-400 leading-relaxed">
              Cloud bookmarks, history, and preferences unlock only after verifying your email address.
            </p>
          </div>
          <div className="rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 p-4 space-y-1.5">
            <KeyRound className="w-4 h-4 text-blue-700 dark:text-blue-400" />
            <div className="text-sm font-semibold">Secure recovery</div>
            <p className="text-xs text-slate-500 dark:text-slate-400 leading-relaxed">
              Reset forgotten passwords through time-limited links sent to your registered email inbox.
            </p>
          </div>
        </div>
      </div>
    );
  }

  const initials = (profile?.displayName || user.displayName || user.email || 'O')
    .trim()
    .slice(0, 2)
    .toUpperCase();
  const providerLabel = user.providerData
    .map((p) => (p.providerId === 'google.com' ? 'Google' : p.providerId === 'password' ? 'Email & Password' : p.providerId))
    .join(', ');

  return (
    <div className="max-w-3xl mx-auto px-4 sm:px-6 py-8 space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold tracking-tight">Account &amp; Profile</h1>
          <p className="text-sm text-slate-500 dark:text-slate-400">
            Manage your private profile, verification status, security, and sync settings.
          </p>
        </div>
        <div className="flex items-center gap-3">
          {onBackToBrowser && (
            <button
              type="button"
              onClick={onBackToBrowser}
              className="text-xs font-medium text-blue-700 dark:text-blue-400 hover:underline cursor-pointer"
            >
              Back to Browser
            </button>
          )}
          <button
            type="button"
            disabled={signingOut}
            onClick={() => void handleSignOut()}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg border border-slate-300 dark:border-slate-700 hover:bg-slate-100 dark:hover:bg-slate-800 text-xs font-medium cursor-pointer disabled:opacity-50"
          >
            <LogOut className="w-3.5 h-3.5" />
            <span>{signingOut ? 'Signing out...' : 'Sign Out'}</span>
          </button>
        </div>
      </div>

      {/* Identity Overview Card */}
      <div className="rounded-2xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 p-6 flex flex-wrap items-center justify-between gap-4">
        <div className="flex items-center gap-4 min-w-0">
          {user.photoURL ? (
            <img
              src={user.photoURL}
              alt={displayName || 'Profile avatar'}
              className="w-14 h-14 rounded-2xl object-cover border border-slate-200 dark:border-slate-700 shrink-0"
              referrerPolicy="no-referrer"
            />
          ) : (
            <div className="w-14 h-14 rounded-2xl bg-blue-700 text-white font-bold text-lg flex items-center justify-center shrink-0">
              {initials}
            </div>
          )}
          <div className="min-w-0 space-y-1">
            <div className="flex flex-wrap items-center gap-2">
              <h2 className="text-lg font-semibold truncate">
                {profile?.displayName || user.displayName || 'Osei Browser User'}
              </h2>
              {user.emailVerified ? (
                <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[11px] font-medium bg-emerald-100 dark:bg-emerald-950/60 text-emerald-800 dark:text-emerald-300">
                  <CheckCircle2 className="w-3 h-3" />
                  Verified
                </span>
              ) : (
                <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[11px] font-medium bg-amber-100 dark:bg-amber-950/60 text-amber-800 dark:text-amber-300">
                  <AlertCircle className="w-3 h-3" />
                  Email unverified
                </span>
              )}
            </div>
            <div className="text-sm text-slate-600 dark:text-slate-300 truncate">{user.email}</div>
            <div className="flex flex-wrap items-center gap-3 text-[11px] text-slate-500 dark:text-slate-400">
              <span>Sign-in: {providerLabel || 'Firebase Auth'}</span>
              <button
                type="button"
                onClick={() => void copyUid()}
                className="inline-flex items-center gap-1 hover:text-slate-800 dark:hover:text-slate-200 cursor-pointer font-mono"
              >
                <Copy className="w-3 h-3" />
                <span>{copiedUid ? 'Copied ID' : `ID: ${user.uid.slice(0, 8)}...`}</span>
              </button>
            </div>
          </div>
        </div>
        {profileLoading && <Loader2 className="w-4 h-4 animate-spin text-slate-400" />}
      </div>

      {/* Email Verification Action Banner */}
      {!user.emailVerified && (
        <div className="rounded-2xl border border-amber-300 dark:border-amber-900 bg-amber-50 dark:bg-amber-950/35 p-5 space-y-3">
          <div className="flex items-start gap-3">
            <Mail className="w-5 h-5 text-amber-700 dark:text-amber-400 shrink-0 mt-0.5" />
            <div className="space-y-1">
              <h3 className="text-sm font-semibold text-amber-900 dark:text-amber-200">
                Verify your email address to enable cloud sync
              </h3>
              <p className="text-xs text-amber-800 dark:text-amber-300/90 leading-relaxed">
                For security, Firestore rules block reading and writing synced bookmarks, history, and preferences until your email address ({user.email}) is verified.
              </p>
            </div>
          </div>
          {verifyNotice && (
            <p
              className={`text-xs font-medium ${
                verifyNotice.type === 'ok'
                  ? 'text-emerald-800 dark:text-emerald-300'
                  : 'text-red-800 dark:text-red-300'
              }`}
            >
              {verifyNotice.text}
            </p>
          )}
          <div className="flex flex-wrap gap-2">
            <button
              type="button"
              disabled={verifyBusy}
              onClick={() => void handleRefreshVerification()}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-amber-700 hover:bg-amber-800 text-white text-xs font-medium cursor-pointer disabled:opacity-60"
            >
              <RefreshCw className={`w-3.5 h-3.5 ${verifyBusy ? 'animate-spin' : ''}`} />
              <span>I’ve Verified — Refresh Status</span>
            </button>
            <button
              type="button"
              disabled={verifyBusy}
              onClick={() => void handleResendVerification()}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg border border-amber-400 dark:border-amber-800 hover:bg-amber-100 dark:hover:bg-amber-900/40 text-amber-900 dark:text-amber-200 text-xs font-medium cursor-pointer disabled:opacity-60"
            >
              <span>Resend Verification Email</span>
            </button>
          </div>
        </div>
      )}

      {/* Profile Settings Form */}
      <form
        onSubmit={handleSaveProfile}
        className="rounded-2xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 p-6 space-y-4"
      >
        <div>
          <h3 className="text-base font-semibold">Profile &amp; Sync Preferences</h3>
          <p className="text-xs text-slate-500 dark:text-slate-400">
            Stored privately under your user ID — invisible to all other accounts.
          </p>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
          <div className="space-y-1">
            <label htmlFor="profile-name" className="text-xs font-medium text-slate-700 dark:text-slate-300">
              Display name
            </label>
            <input
              id="profile-name"
              type="text"
              maxLength={AUTH_LIMITS.MAX_NAME_LENGTH}
              value={displayName}
              onChange={(e) => setDisplayName(e.target.value)}
              className="w-full h-10 px-3 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 text-sm focus:outline-none focus:ring-2 focus:ring-blue-600/30 focus:border-blue-600"
              required
            />
          </div>

          <div className="space-y-1">
            <label htmlFor="profile-engine" className="text-xs font-medium text-slate-700 dark:text-slate-300">
              Preferred search engine
            </label>
            <select
              id="profile-engine"
              value={preferredEngine}
              onChange={(e) => setPreferredEngine(e.target.value as SearchEngineId)}
              className="w-full h-10 px-3 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 text-sm focus:outline-none focus:ring-2 focus:ring-blue-600/30 focus:border-blue-600"
            >
              {SEARCH_ENGINES.map((engine) => (
                <option key={engine.id} value={engine.id}>
                  {engine.name}
                </option>
              ))}
            </select>
          </div>
        </div>

        <div className="space-y-1">
          <div className="flex items-center justify-between text-xs">
            <label htmlFor="profile-bio" className="font-medium text-slate-700 dark:text-slate-300">
              Bio / Note (optional)
            </label>
            <span className="text-slate-400">
              {bio.length}/{AUTH_LIMITS.MAX_BIO_LENGTH}
            </span>
          </div>
          <textarea
            id="profile-bio"
            rows={2}
            maxLength={AUTH_LIMITS.MAX_BIO_LENGTH}
            value={bio}
            onChange={(e) => setBio(e.target.value)}
            placeholder="Personal note for this browser profile"
            className="w-full px-3 py-2 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 text-sm focus:outline-none focus:ring-2 focus:ring-blue-600/30 focus:border-blue-600 resize-none"
          />
        </div>

        <label className="flex items-start gap-3 p-3 rounded-xl border border-slate-200 dark:border-slate-800 cursor-pointer">
          <input
            type="checkbox"
            checked={syncEnabled}
            onChange={(e) => setSyncEnabled(e.target.checked)}
            className="mt-0.5 accent-blue-700"
          />
          <div className="text-xs space-y-0.5">
            <div className="font-medium text-slate-800 dark:text-slate-100">
              Sync bookmarks, history &amp; settings when verified
            </div>
            <div className="text-slate-500 dark:text-slate-400">
              Private (incognito) tabs are never synced or recorded to your account history.
            </div>
          </div>
        </label>

        {profileNotice && (
          <p
            className={`text-xs font-medium ${
              profileNotice.type === 'ok'
                ? 'text-emerald-700 dark:text-emerald-400'
                : 'text-red-700 dark:text-red-400'
            }`}
          >
            {profileNotice.text}
          </p>
        )}

        <div className="flex justify-end">
          <button
            type="submit"
            disabled={savingProfile}
            className="inline-flex items-center gap-2 px-4 py-2 rounded-lg bg-blue-700 hover:bg-blue-800 disabled:opacity-60 text-white text-xs font-medium cursor-pointer"
          >
            {savingProfile && <Loader2 className="w-3.5 h-3.5 animate-spin" />}
            <span>Save Changes</span>
          </button>
        </div>
      </form>

      {/* Password & Security Card */}
      <div className="rounded-2xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 p-6 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <h3 className="text-base font-semibold">Security &amp; Password</h3>
            <p className="text-xs text-slate-500 dark:text-slate-400">
              Change your password after re-authenticating, or send a reset link to your email.
            </p>
          </div>
          {hasPasswordProvider && user.email && (
            <button
              type="button"
              disabled={pwBusy}
              onClick={() => void handleSendResetFromProfile()}
              className="text-xs font-medium text-blue-700 dark:text-blue-400 hover:underline cursor-pointer disabled:opacity-50"
            >
              Email reset link instead
            </button>
          )}
        </div>

        {hasPasswordProvider ? (
          <form onSubmit={handleChangePassword} className="space-y-3" noValidate>
            <div className="space-y-1">
              <label htmlFor="pw-current" className="text-xs font-medium text-slate-700 dark:text-slate-300">
                Current password
              </label>
              <input
                id="pw-current"
                type="password"
                autoComplete="current-password"
                value={currentPassword}
                onChange={(e) => setCurrentPassword(e.target.value)}
                className="w-full h-10 px-3 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 text-sm focus:outline-none focus:ring-2 focus:ring-blue-600/30 focus:border-blue-600"
              />
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <div className="space-y-1">
                <label htmlFor="pw-new" className="text-xs font-medium text-slate-700 dark:text-slate-300">
                  New password
                </label>
                <input
                  id="pw-new"
                  type="password"
                  autoComplete="new-password"
                  value={newPassword}
                  onChange={(e) => setNewPassword(e.target.value)}
                  placeholder="Min. 8 chars, A-Z, a-z, 0-9"
                  className="w-full h-10 px-3 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 text-sm focus:outline-none focus:ring-2 focus:ring-blue-600/30 focus:border-blue-600"
                />
              </div>
              <div className="space-y-1">
                <label htmlFor="pw-confirm" className="text-xs font-medium text-slate-700 dark:text-slate-300">
                  Confirm new password
                </label>
                <input
                  id="pw-confirm"
                  type="password"
                  autoComplete="new-password"
                  value={confirmNewPassword}
                  onChange={(e) => setConfirmNewPassword(e.target.value)}
                  className="w-full h-10 px-3 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 text-sm focus:outline-none focus:ring-2 focus:ring-blue-600/30 focus:border-blue-600"
                />
              </div>
            </div>

            {newPassword.length > 0 && (
              <div className="text-[11px] text-slate-500 dark:text-slate-400">
                Strength: <strong className="text-slate-700 dark:text-slate-200">{strength.label}</strong>
              </div>
            )}

            {pwNotice && (
              <p
                className={`text-xs font-medium ${
                  pwNotice.type === 'ok'
                    ? 'text-emerald-700 dark:text-emerald-400'
                    : 'text-red-700 dark:text-red-400'
                }`}
              >
                {pwNotice.text}
              </p>
            )}

            <div className="flex justify-end">
              <button
                type="submit"
                disabled={pwBusy}
                className="inline-flex items-center gap-2 px-4 py-2 rounded-lg bg-slate-900 dark:bg-slate-100 hover:opacity-90 text-white dark:text-slate-900 text-xs font-medium cursor-pointer disabled:opacity-60"
              >
                {pwBusy && <Loader2 className="w-3.5 h-3.5 animate-spin" />}
                <span>Update Password</span>
              </button>
            </div>
          </form>
        ) : (
          <div className="rounded-xl border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-950 p-3.5 text-xs text-slate-600 dark:text-slate-300 leading-relaxed">
            You signed in using <strong>Google</strong>. Your password and two-factor security are managed directly by your Google account.
          </div>
        )}
      </div>

      {/* Danger Zone: Delete Account */}
      <div className="rounded-2xl border border-red-200 dark:border-red-900/60 bg-white dark:bg-slate-900 p-6 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h3 className="text-base font-semibold text-red-700 dark:text-red-400">Delete Account</h3>
            <p className="text-xs text-slate-500 dark:text-slate-400">
              Permanently remove your Osei Browser profile, synced bookmarks, history, and preferences.
            </p>
          </div>
          {!showDeleteConfirm && (
            <button
              type="button"
              onClick={() => {
                setShowDeleteConfirm(true);
                setDeleteError(null);
              }}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg border border-red-300 dark:border-red-800 text-red-700 dark:text-red-400 hover:bg-red-50 dark:hover:bg-red-950/40 text-xs font-medium cursor-pointer"
            >
              <Trash2 className="w-3.5 h-3.5" />
              <span>Delete Account</span>
            </button>
          )}
        </div>

        {showDeleteConfirm && (
          <form onSubmit={handleDeleteAccount} className="space-y-3 pt-2 border-t border-red-100 dark:border-red-900/40">
            <p className="text-xs text-red-800 dark:text-red-300">
              This action cannot be undone. {hasPasswordProvider ? 'Enter your current password to confirm.' : 'You will be asked to confirm via Google.'}
            </p>
            {hasPasswordProvider && (
              <input
                type="password"
                value={deletePassword}
                onChange={(e) => setDeletePassword(e.target.value)}
                placeholder="Current password"
                className="w-full max-w-sm h-10 px-3 rounded-lg border border-red-300 dark:border-red-800 bg-white dark:bg-slate-950 text-sm focus:outline-none focus:ring-2 focus:ring-red-600/30"
                required
              />
            )}
            {deleteError && <p className="text-xs font-medium text-red-700 dark:text-red-400">{deleteError}</p>}
            <div className="flex flex-wrap gap-2">
              <button
                type="submit"
                disabled={deleteBusy}
                className="inline-flex items-center gap-1.5 px-4 py-2 rounded-lg bg-red-700 hover:bg-red-800 text-white text-xs font-medium cursor-pointer disabled:opacity-60"
              >
                {deleteBusy && <Loader2 className="w-3.5 h-3.5 animate-spin" />}
                <span>Permanently Delete Account</span>
              </button>
              <button
                type="button"
                onClick={() => {
                  setShowDeleteConfirm(false);
                  setDeletePassword('');
                  setDeleteError(null);
                }}
                className="px-4 py-2 rounded-lg border border-slate-300 dark:border-slate-700 text-xs font-medium cursor-pointer"
              >
                Cancel
              </button>
            </div>
          </form>
        )}
      </div>
    </div>
  );
}
