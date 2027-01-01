import { FormEvent, useEffect, useState } from 'react';
import {
  AlertCircle,
  ArrowLeft,
  Check,
  CheckCircle2,
  Eye,
  EyeOff,
  Loader2,
  Lock,
  Mail,
  ShieldCheck,
  User,
  X,
} from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { OseiLogo } from './OseiLogo';
import {
  AUTH_LIMITS,
  evaluatePasswordStrength,
  mapAuthError,
  validateDisplayName,
  validateEmail,
  validateNewPassword,
} from '../utils/authValidation';

export type AuthScreenMode = 'signin' | 'signup' | 'forgot';

interface AuthModalProps {
  open: boolean;
  initialMode?: AuthScreenMode;
  onClose: () => void;
  onSuccess?: (mode: 'signin' | 'signup', verificationSent?: boolean) => void;
}

export function AuthModal({
  open,
  initialMode = 'signin',
  onClose,
  onSuccess,
}: AuthModalProps) {
  const {
    isConfigured,
    backendStatus,
    backendError,
    registerWithEmail,
    signInWithEmail,
    signInWithGoogle,
    sendPasswordReset,
  } = useAuth();

  const [mode, setMode] = useState<AuthScreenMode>(initialMode);
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [googleSubmitting, setGoogleSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [providerTip, setProviderTip] = useState(false);
  const [resetSent, setResetSent] = useState(false);
  const [signupComplete, setSignupComplete] = useState<{
    email: string;
    verificationSent: boolean;
  } | null>(null);

  useEffect(() => {
    if (open) {
      setMode(initialMode);
      setError(null);
      setProviderTip(false);
      setResetSent(false);
      setSignupComplete(null);
      setPassword('');
      setConfirmPassword('');
      setShowPassword(false);
    }
  }, [open, initialMode]);

  useEffect(() => {
    if (!open) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [open, onClose]);

  if (!open) return null;

  const strength = evaluatePasswordStrength(password);
  const backendUnavailable = !isConfigured || backendStatus === 'offline' || backendStatus === 'unconfigured';

  const switchMode = (next: AuthScreenMode) => {
    setMode(next);
    setError(null);
    setProviderTip(false);
    setResetSent(false);
    setSignupComplete(null);
    setPassword('');
    setConfirmPassword('');
  };

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    setProviderTip(false);

    if (backendUnavailable) {
      setError(
        backendError ||
          'Authentication backend is currently unavailable. Check your connection and Firebase setup.'
      );
      return;
    }

    const emailErr = validateEmail(email);
    if (emailErr) {
      setError(emailErr);
      return;
    }

    if (mode === 'forgot') {
      setSubmitting(true);
      try {
        await sendPasswordReset(email);
        setResetSent(true);
      } catch (err) {
        const mapped = mapAuthError(err);
        setError(mapped.message);
        if (mapped.isProviderDisabled) setProviderTip(true);
      } finally {
        setSubmitting(false);
      }
      return;
    }

    if (mode === 'signup') {
      const nameErr = validateDisplayName(name);
      if (nameErr) {
        setError(nameErr);
        return;
      }
      const passErr = validateNewPassword(password);
      if (passErr) {
        setError(passErr);
        return;
      }
      if (password !== confirmPassword) {
        setError('Passwords do not match. Please re-enter your confirmation password.');
        return;
      }

      setSubmitting(true);
      try {
        const { verificationSent } = await registerWithEmail(name, email, password);
        setSignupComplete({ email: email.trim(), verificationSent });
        onSuccess?.('signup', verificationSent);
      } catch (err) {
        const mapped = mapAuthError(err);
        setError(mapped.message);
        if (mapped.isProviderDisabled) setProviderTip(true);
      } finally {
        setSubmitting(false);
      }
      return;
    }

    // Sign in
    if (!password) {
      setError('Please enter your password.');
      return;
    }

    setSubmitting(true);
    try {
      await signInWithEmail(email, password);
      onSuccess?.('signin');
      onClose();
    } catch (err) {
      const mapped = mapAuthError(err);
      setError(mapped.message);
      if (mapped.isProviderDisabled) setProviderTip(true);
    } finally {
      setSubmitting(false);
    }
  };

  const handleGoogleSignIn = async () => {
    setError(null);
    setProviderTip(false);
    if (backendUnavailable) {
      setError(
        backendError ||
          'Authentication backend is currently unavailable. Check your connection and Firebase setup.'
      );
      return;
    }
    setGoogleSubmitting(true);
    try {
      await signInWithGoogle();
      onSuccess?.('signin');
      onClose();
    } catch (err) {
      const mapped = mapAuthError(err);
      setError(mapped.message);
    } finally {
      setGoogleSubmitting(false);
    }
  };

  const barColor =
    strength.score <= 1
      ? 'bg-red-500'
      : strength.score === 2
        ? 'bg-amber-500'
        : strength.score === 3
          ? 'bg-blue-600'
          : 'bg-emerald-600';

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-950/60 backdrop-blur-sm overflow-y-auto"
      role="dialog"
      aria-modal="true"
      aria-labelledby="osei-auth-title"
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose();
      }}
    >
      <div className="relative w-full max-w-4xl grid grid-cols-1 md:grid-cols-12 rounded-2xl overflow-hidden border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 shadow-2xl my-auto">
        {/* Left Brand Column */}
        <div className="hidden md:flex md:col-span-5 flex-col justify-between p-8 bg-slate-900 text-white relative overflow-hidden">
          <div className="space-y-6 relative z-10">
            <div className="flex items-center gap-3">
              <div className="w-10 h-10 rounded-xl bg-white/10 flex items-center justify-center border border-white/15">
                <OseiLogo className="w-6 h-6" />
              </div>
              <div>
                <div className="font-bold tracking-tight text-base">Osei Browser</div>
                <div className="text-xs text-slate-400">Account &amp; Private Sync</div>
              </div>
            </div>

            <div className="space-y-3 pt-4">
              <h2 className="text-2xl font-bold tracking-tight leading-snug">
                Your browsing, securely isolated to you.
              </h2>
              <p className="text-sm text-slate-300 leading-relaxed">
                Sign in to sync your bookmarks, history, and preferences privately across sessions with verified ownership rules.
              </p>
            </div>

            <div className="space-y-3 pt-2 text-xs text-slate-300">
              <div className="flex items-start gap-2.5">
                <ShieldCheck className="w-4 h-4 text-blue-400 shrink-0 mt-0.5" />
                <span>Passwords are hashed &amp; verified directly by Firebase Authentication — never stored in plain text.</span>
              </div>
              <div className="flex items-start gap-2.5">
                <Mail className="w-4 h-4 text-blue-400 shrink-0 mt-0.5" />
                <span>Email verification gates synced browser data so only verified owners can write or read cloud records.</span>
              </div>
              <div className="flex items-start gap-2.5">
                <Lock className="w-4 h-4 text-blue-400 shrink-0 mt-0.5" />
                <span>Strict per-user isolation ensures no account can access another user’s profile, bookmarks, or history.</span>
              </div>
            </div>
          </div>

          <div className="text-[11px] text-slate-400 pt-8 relative z-10">
            Osei Browser · com.osei.browser
          </div>
          <div className="pointer-events-none absolute -bottom-24 -right-24 w-72 h-72 rounded-full bg-blue-700/25 blur-3xl" />
        </div>

        {/* Right Form Column */}
        <div className="md:col-span-7 p-6 sm:p-8 flex flex-col justify-center">
          <button
            type="button"
            onClick={onClose}
            aria-label="Close account modal"
            className="absolute right-4 top-4 w-8 h-8 rounded-lg flex items-center justify-center text-slate-500 hover:text-slate-900 dark:hover:text-slate-100 hover:bg-slate-100 dark:hover:bg-slate-800 cursor-pointer"
          >
            <X className="w-4 h-4" />
          </button>

          {signupComplete ? (
            <div className="space-y-5 py-4 text-center max-w-sm mx-auto">
              <div className="w-12 h-12 rounded-2xl bg-emerald-100 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-400 flex items-center justify-center mx-auto">
                <CheckCircle2 className="w-6 h-6" />
              </div>
              <div className="space-y-2">
                <h1 id="osei-auth-title" className="text-xl font-bold tracking-tight">
                  Account created
                </h1>
                <p className="text-sm text-slate-600 dark:text-slate-300 leading-relaxed">
                  {signupComplete.verificationSent ? (
                    <>
                      We sent a verification link to <strong>{signupComplete.email}</strong>. Open your inbox and click the link to unlock encrypted cloud sync.
                    </>
                  ) : (
                    <>
                      Your account for <strong>{signupComplete.email}</strong> is ready. Open your Account Settings to resend a verification email.
                    </>
                  )}
                </p>
              </div>
              <div className="pt-2 flex flex-col gap-2">
                <button
                  type="button"
                  onClick={onClose}
                  className="w-full h-11 rounded-xl bg-blue-700 hover:bg-blue-800 text-white text-sm font-medium cursor-pointer transition-colors"
                >
                  Continue to Account
                </button>
              </div>
            </div>
          ) : resetSent ? (
            <div className="space-y-5 py-4 text-center max-w-sm mx-auto">
              <div className="w-12 h-12 rounded-2xl bg-blue-100 dark:bg-blue-950/60 text-blue-700 dark:text-blue-400 flex items-center justify-center mx-auto">
                <Mail className="w-6 h-6" />
              </div>
              <div className="space-y-2">
                <h1 id="osei-auth-title" className="text-xl font-bold tracking-tight">
                  Check your inbox
                </h1>
                <p className="text-sm text-slate-600 dark:text-slate-300 leading-relaxed">
                  If an Osei Browser account exists for <strong>{email.trim()}</strong>, Firebase has sent a secure password reset link. Check spam or junk folders if you don’t see it within a minute.
                </p>
              </div>
              <div className="flex flex-col gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => switchMode('signin')}
                  className="w-full h-11 rounded-xl bg-blue-700 hover:bg-blue-800 text-white text-sm font-medium cursor-pointer transition-colors"
                >
                  Back to Sign In
                </button>
              </div>
            </div>
          ) : (
            <div className="space-y-5">
              {/* Mobile Logo */}
              <div className="flex md:hidden items-center gap-2.5 pb-1">
                <OseiLogo className="w-6 h-6" />
                <span className="font-bold tracking-tight text-sm">Osei Browser</span>
              </div>

              <div className="space-y-1.5 pr-8">
                {mode === 'forgot' && (
                  <button
                    type="button"
                    onClick={() => switchMode('signin')}
                    className="inline-flex items-center gap-1 text-xs font-medium text-blue-700 dark:text-blue-400 hover:underline mb-2 cursor-pointer"
                  >
                    <ArrowLeft className="w-3.5 h-3.5" />
                    <span>Back to Sign In</span>
                  </button>
                )}
                <h1 id="osei-auth-title" className="text-2xl font-bold tracking-tight">
                  {mode === 'signin'
                    ? 'Sign in to Osei Browser'
                    : mode === 'signup'
                      ? 'Create your account'
                      : 'Reset your password'}
                </h1>
                <p className="text-sm text-slate-500 dark:text-slate-400">
                  {mode === 'signin'
                    ? 'Access your private profile, bookmarks, and synced preferences.'
                    : mode === 'signup'
                      ? 'Set up a real, verified account backed by Firebase Authentication.'
                      : 'Enter your account email and we will send a secure reset link.'}
                </p>
              </div>

              {/* Mode Switch Tabs */}
              {mode !== 'forgot' && (
                <div className="grid grid-cols-2 p-1 rounded-xl bg-slate-100 dark:bg-slate-800 text-xs font-medium">
                  <button
                    type="button"
                    onClick={() => switchMode('signin')}
                    className={`h-9 rounded-lg transition-colors cursor-pointer ${
                      mode === 'signin'
                        ? 'bg-white dark:bg-slate-950 text-slate-900 dark:text-slate-100 shadow-xs'
                        : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-100'
                    }`}
                  >
                    Sign In
                  </button>
                  <button
                    type="button"
                    onClick={() => switchMode('signup')}
                    className={`h-9 rounded-lg transition-colors cursor-pointer ${
                      mode === 'signup'
                        ? 'bg-white dark:bg-slate-950 text-slate-900 dark:text-slate-100 shadow-xs'
                        : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-100'
                    }`}
                  >
                    Create Account
                  </button>
                </div>
              )}

              {backendUnavailable && (
                <div className="flex items-start gap-2.5 rounded-xl border border-amber-300 dark:border-amber-900 bg-amber-50 dark:bg-amber-950/40 p-3 text-xs text-amber-900 dark:text-amber-200 leading-relaxed">
                  <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
                  <span>
                    {backendError ||
                      'Backend authentication is not connected. Verify your Firebase connection and try again.'}
                  </span>
                </div>
              )}

              {error && (
                <div
                  role="alert"
                  className="flex items-start gap-2.5 rounded-xl border border-red-300 dark:border-red-900 bg-red-50 dark:bg-red-950/40 p-3 text-xs text-red-800 dark:text-red-200 leading-relaxed"
                >
                  <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
                  <div className="space-y-1">
                    <div>{error}</div>
                    {providerTip && (
                      <div className="text-[11px] opacity-90">
                        You can also sign in right away with Google below while enabling Email/Password in Firebase Console.
                      </div>
                    )}
                  </div>
                </div>
              )}

              <form onSubmit={handleSubmit} className="space-y-3.5" noValidate>
                {mode === 'signup' && (
                  <div className="space-y-1">
                    <label htmlFor="auth-name" className="text-xs font-medium text-slate-700 dark:text-slate-300">
                      Full name
                    </label>
                    <div className="relative">
                      <User className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
                      <input
                        id="auth-name"
                        type="text"
                        autoComplete="name"
                        maxLength={AUTH_LIMITS.MAX_NAME_LENGTH}
                        value={name}
                        onChange={(e) => setName(e.target.value)}
                        placeholder="Kwame Osei"
                        className="w-full h-11 pl-10 pr-3 rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 text-sm focus:outline-none focus:ring-2 focus:ring-blue-600/30 focus:border-blue-600"
                        required
                      />
                    </div>
                  </div>
                )}

                <div className="space-y-1">
                  <label htmlFor="auth-email" className="text-xs font-medium text-slate-700 dark:text-slate-300">
                    Email address
                  </label>
                  <div className="relative">
                    <Mail className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
                    <input
                      id="auth-email"
                      type="email"
                      autoComplete="email"
                      maxLength={AUTH_LIMITS.MAX_EMAIL_LENGTH}
                      value={email}
                      onChange={(e) => setEmail(e.target.value)}
                      placeholder="you@example.com"
                      className="w-full h-11 pl-10 pr-3 rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 text-sm focus:outline-none focus:ring-2 focus:ring-blue-600/30 focus:border-blue-600"
                      required
                    />
                  </div>
                </div>

                {mode !== 'forgot' && (
                  <div className="space-y-1">
                    <div className="flex items-center justify-between">
                      <label htmlFor="auth-password" className="text-xs font-medium text-slate-700 dark:text-slate-300">
                        Password
                      </label>
                      {mode === 'signin' && (
                        <button
                          type="button"
                          onClick={() => switchMode('forgot')}
                          className="text-xs font-medium text-blue-700 dark:text-blue-400 hover:underline cursor-pointer"
                        >
                          Forgot password?
                        </button>
                      )}
                    </div>
                    <div className="relative">
                      <Lock className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
                      <input
                        id="auth-password"
                        type={showPassword ? 'text' : 'password'}
                        autoComplete={mode === 'signup' ? 'new-password' : 'current-password'}
                        value={password}
                        onChange={(e) => setPassword(e.target.value)}
                        placeholder={mode === 'signup' ? 'At least 8 characters' : 'Enter your password'}
                        className="w-full h-11 pl-10 pr-10 rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 text-sm focus:outline-none focus:ring-2 focus:ring-blue-600/30 focus:border-blue-600"
                        required
                      />
                      <button
                        type="button"
                        onClick={() => setShowPassword((prev) => !prev)}
                        aria-label={showPassword ? 'Hide password' : 'Show password'}
                        className="absolute right-2.5 top-1/2 -translate-y-1/2 p-1 text-slate-400 hover:text-slate-700 dark:hover:text-slate-200 cursor-pointer"
                      >
                        {showPassword ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
                      </button>
                    </div>

                    {mode === 'signup' && password.length > 0 && (
                      <div className="pt-1.5 space-y-2">
                        <div className="flex items-center justify-between text-[11px]">
                          <span className="text-slate-500 dark:text-slate-400">Password strength</span>
                          <span className="font-medium text-slate-700 dark:text-slate-300">{strength.label}</span>
                        </div>
                        <div className="grid grid-cols-4 gap-1 h-1.5">
                          {[0, 1, 2, 3].map((idx) => (
                            <div
                              key={idx}
                              className={`rounded-full transition-colors ${
                                idx < strength.score ? barColor : 'bg-slate-200 dark:bg-slate-800'
                              }`}
                            />
                          ))}
                        </div>
                        <div className="grid grid-cols-2 gap-x-3 gap-y-1 text-[11px] text-slate-500 dark:text-slate-400">
                          <StrengthItem ok={strength.checks.minLength} label="8+ characters" />
                          <StrengthItem ok={strength.checks.hasUpper} label="Uppercase letter" />
                          <StrengthItem ok={strength.checks.hasLower} label="Lowercase letter" />
                          <StrengthItem ok={strength.checks.hasNumber} label="At least one number" />
                        </div>
                      </div>
                    )}
                  </div>
                )}

                {mode === 'signup' && (
                  <div className="space-y-1">
                    <label htmlFor="auth-confirm" className="text-xs font-medium text-slate-700 dark:text-slate-300">
                      Confirm password
                    </label>
                    <div className="relative">
                      <Lock className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
                      <input
                        id="auth-confirm"
                        type={showPassword ? 'text' : 'password'}
                        autoComplete="new-password"
                        value={confirmPassword}
                        onChange={(e) => setConfirmPassword(e.target.value)}
                        placeholder="Re-enter your password"
                        className="w-full h-11 pl-10 pr-3 rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 text-sm focus:outline-none focus:ring-2 focus:ring-blue-600/30 focus:border-blue-600"
                        required
                      />
                    </div>
                  </div>
                )}

                <button
                  type="submit"
                  disabled={submitting || googleSubmitting}
                  className="w-full h-11 mt-1 inline-flex items-center justify-center gap-2 rounded-xl bg-blue-700 hover:bg-blue-800 disabled:opacity-60 text-white text-sm font-medium transition-colors cursor-pointer"
                >
                  {submitting && <Loader2 className="w-4 h-4 animate-spin" />}
                  <span>
                    {mode === 'signin'
                      ? 'Sign In'
                      : mode === 'signup'
                        ? 'Create Account'
                        : 'Send Reset Link'}
                  </span>
                </button>
              </form>

              {mode !== 'forgot' && (
                <>
                  <div className="flex items-center gap-3 text-[11px] text-slate-400">
                    <div className="h-px flex-1 bg-slate-200 dark:bg-slate-800" />
                    <span>or continue with</span>
                    <div className="h-px flex-1 bg-slate-200 dark:bg-slate-800" />
                  </div>

                  <button
                    type="button"
                    disabled={submitting || googleSubmitting}
                    onClick={() => void handleGoogleSignIn()}
                    className="w-full h-11 inline-flex items-center justify-center gap-2.5 rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 hover:bg-slate-50 dark:hover:bg-slate-800 disabled:opacity-60 text-sm font-medium text-slate-800 dark:text-slate-100 transition-colors cursor-pointer"
                  >
                    {googleSubmitting ? (
                      <Loader2 className="w-4 h-4 animate-spin" />
                    ) : (
                      <GoogleGlyph />
                    )}
                    <span>Continue with Google</span>
                  </button>
                </>
              )}
            </div>
          )}
        </div>
      </div>
    </div>
  );
}

function StrengthItem({ ok, label }: { ok: boolean; label: string }) {
  return (
    <span className={`inline-flex items-center gap-1 ${ok ? 'text-emerald-700 dark:text-emerald-400' : ''}`}>
      <Check className={`w-3 h-3 ${ok ? 'opacity-100' : 'opacity-30'}`} />
      <span>{label}</span>
    </span>
  );
}

function GoogleGlyph() {
  return (
    <svg viewBox="0 0 24 24" className="w-4 h-4" aria-hidden="true">
      <path
        fill="#4285F4"
        d="M22.56 12.25c0-.78-.07-1.53-.2-2.25H12v4.26h5.92c-.26 1.37-1.04 2.53-2.21 3.31v2.77h3.57c2.08-1.92 3.28-4.74 3.28-8.09z"
      />
      <path
        fill="#34A853"
        d="M12 23c2.97 0 5.46-.98 7.28-2.66l-3.57-2.77c-.98.66-2.23 1.06-3.71 1.06-2.86 0-5.29-1.93-6.16-4.53H2.18v2.84C3.99 20.53 7.7 23 12 23z"
      />
      <path
        fill="#FBBC05"
        d="M5.84 14.09c-.22-.66-.35-1.36-.35-2.09s.13-1.43.35-2.09V7.07H2.18C1.43 8.55 1 10.22 1 12s.43 3.45 1.18 4.93l2.85-2.22.81-.62z"
      />
      <path
        fill="#EA4335"
        d="M12 5.38c1.62 0 3.06.56 4.21 1.64l3.15-3.15C17.45 2.09 14.97 1 12 1 7.7 1 3.99 3.47 2.18 7.07l3.66 2.84c.87-2.6 3.3-4.53 6.16-4.53z"
      />
    </svg>
  );
}
