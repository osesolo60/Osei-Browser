// Validation constants synchronized verbatim with firebase-blueprint.json & firestore.rules
export const AUTH_LIMITS = {
  MAX_ID_LENGTH: 128,
  MIN_NAME_LENGTH: 1,
  MAX_NAME_LENGTH: 80,
  MIN_EMAIL_LENGTH: 3,
  MAX_EMAIL_LENGTH: 254,
  MAX_PHOTO_URL_LENGTH: 500,
  MAX_BIO_LENGTH: 300,
  MAX_BOOKMARK_TITLE_LENGTH: 160,
  MAX_BOOKMARK_FOLDER_LENGTH: 60,
  MAX_HISTORY_TITLE_LENGTH: 200,
  MAX_URL_LENGTH: 2048,
  MIN_PASSWORD_LENGTH: 8,
} as const;

export const DOC_ID_PATTERN = /^[a-zA-Z0-9_-]+$/;
export const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
export const HTTP_URL_PATTERN = /^https?:\/\/.+/;

export interface PasswordStrength {
  score: 0 | 1 | 2 | 3 | 4;
  label: string;
  checks: {
    minLength: boolean;
    hasLower: boolean;
    hasUpper: boolean;
    hasNumber: boolean;
    hasSymbol: boolean;
  };
}

export function evaluatePasswordStrength(password: string): PasswordStrength {
  const checks = {
    minLength: password.length >= AUTH_LIMITS.MIN_PASSWORD_LENGTH,
    hasLower: /[a-z]/.test(password),
    hasUpper: /[A-Z]/.test(password),
    hasNumber: /\d/.test(password),
    hasSymbol: /[^a-zA-Z0-9]/.test(password),
  };

  let passed = 0;
  if (checks.minLength) passed += 1;
  if (checks.hasLower && checks.hasUpper) passed += 1;
  if (checks.hasNumber) passed += 1;
  if (checks.hasSymbol) passed += 1;

  const score = Math.min(4, passed) as 0 | 1 | 2 | 3 | 4;
  const labels = ['Too weak', 'Weak', 'Fair', 'Strong', 'Very strong'];
  return { score, label: labels[score], checks };
}

export function sanitizeDocId(raw: string): string {
  const cleaned = raw.replace(/[^a-zA-Z0-9_-]/g, '-').slice(0, AUTH_LIMITS.MAX_ID_LENGTH);
  return cleaned || `id-${Date.now()}`;
}

export function validateDisplayName(name: string): string | null {
  const trimmed = name.trim();
  if (!trimmed) return 'Please enter your full name.';
  if (trimmed.length > AUTH_LIMITS.MAX_NAME_LENGTH) {
    return `Name must be ${AUTH_LIMITS.MAX_NAME_LENGTH} characters or fewer.`;
  }
  return null;
}

export function validateEmail(email: string): string | null {
  const trimmed = email.trim();
  if (!trimmed) return 'Please enter your email address.';
  if (trimmed.length > AUTH_LIMITS.MAX_EMAIL_LENGTH || !EMAIL_PATTERN.test(trimmed)) {
    return 'Please enter a valid email address.';
  }
  return null;
}

export function validateNewPassword(password: string): string | null {
  if (password.length < AUTH_LIMITS.MIN_PASSWORD_LENGTH) {
    return `Password must be at least ${AUTH_LIMITS.MIN_PASSWORD_LENGTH} characters long.`;
  }
  const { checks } = evaluatePasswordStrength(password);
  if (!checks.hasUpper || !checks.hasLower || !checks.hasNumber) {
    return 'Use a mix of uppercase, lowercase, and at least one number.';
  }
  return null;
}

export interface MappedAuthError {
  message: string;
  isProviderDisabled?: boolean;
  isBackendOffline?: boolean;
  requiresRecentLogin?: boolean;
}

export function mapAuthError(error: unknown): MappedAuthError {
  const code =
    typeof error === 'object' && error !== null && 'code' in error
      ? String((error as { code: unknown }).code)
      : '';
  const rawMessage = error instanceof Error ? error.message : String(error);

  switch (code) {
    case 'auth/operation-not-allowed':
      return {
        message:
          'Email/Password sign-in is not enabled in Firebase Authentication yet. Enable it in Firebase Console → Authentication → Sign-in method → Email/Password.',
        isProviderDisabled: true,
      };
    case 'auth/email-already-in-use':
      return { message: 'An account with this email already exists. Try signing in instead.' };
    case 'auth/invalid-email':
      return { message: 'Please enter a valid email address.' };
    case 'auth/invalid-credential':
    case 'auth/wrong-password':
    case 'auth/user-not-found':
      return { message: 'Incorrect email or password. Please check your details and try again.' };
    case 'auth/user-disabled':
      return { message: 'This account has been disabled. Contact support for help.' };
    case 'auth/weak-password':
      return { message: 'Password is too weak. Use at least 8 characters with letters and numbers.' };
    case 'auth/too-many-requests':
      return {
        message:
          'Too many attempts in a short time. Please wait a few minutes before trying again.',
      };
    case 'auth/network-request-failed':
      return {
        message:
          'Could not reach the authentication server. Check your internet connection and try again.',
        isBackendOffline: true,
      };
    case 'auth/requires-recent-login':
      return {
        message:
          'For your security, please sign out and sign back in (or re-enter your current password) before making this change.',
        requiresRecentLogin: true,
      };
    case 'auth/popup-closed-by-user':
      return { message: 'Sign-in popup was closed before completing.' };
    case 'auth/popup-blocked':
      return { message: 'Your browser blocked the sign-in popup. Allow popups and try again.' };
    case 'auth/unauthorized-domain':
      return {
        message:
          'This domain is not yet authorized in Firebase Authentication. Add it under Authentication → Settings → Authorized domains.',
      };
    case 'auth/invalid-api-key':
    case 'auth/configuration-not-found':
      return {
        message:
          'Firebase Authentication is not configured yet for this project. Verify your Firebase setup in the console.',
        isBackendOffline: true,
      };
    default:
      if (/client is offline|network/i.test(rawMessage)) {
        return {
          message: 'Unable to connect to the authentication server right now. Please try again.',
          isBackendOffline: true,
        };
      }
      return { message: rawMessage || 'Authentication request failed. Please try again.' };
  }
}
