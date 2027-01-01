import { SEARCH_ENGINES, SearchEngineId } from '../types';

export const HOME_URL = 'osei://home';

const BLOCKED_SCHEMES = new Set([
  'javascript',
  'vbscript',
  'data',
  'file',
  'content',
  'about',
  'blob',
  'chrome',
  'intent',
]);

const DOMAIN_REGEX =
  /^(localhost|([a-zA-Z0-9-]+\.)+[a-zA-Z]{2,63}|(\d{1,3}\.){3}\d{1,3})(:\d{1,5})?(\/.*)?$/;

export type ResolvedAddress =
  | { kind: 'url'; url: string; isHttps: boolean; host: string }
  | { kind: 'search'; query: string; url: string; host: string }
  | { kind: 'blocked'; scheme: string; reason: string }
  | { kind: 'invalid'; reason: string };

export function extractScheme(input: string): string | null {
  const colonIdx = input.indexOf(':');
  if (colonIdx <= 0) return null;
  const slashIdx = input.indexOf('/');
  if (slashIdx > 0 && slashIdx < colonIdx) return null;
  const candidate = input.slice(0, colonIdx);
  return /^[a-zA-Z][a-zA-Z0-9+.-]*$/.test(candidate) ? candidate.toLowerCase() : null;
}

export function extractHost(url: string): string {
  try {
    return new URL(url).hostname.replace(/^www\./, '');
  } catch {
    return '';
  }
}

export function resolveAddress(rawInput: string, searchEngineId: SearchEngineId): ResolvedAddress {
  const trimmed = rawInput.trim();
  if (!trimmed) {
    return { kind: 'invalid', reason: 'Enter a website address or search term.' };
  }

  const scheme = extractScheme(trimmed);
  if (scheme) {
    if (BLOCKED_SCHEMES.has(scheme)) {
      return {
        kind: 'blocked',
        scheme,
        reason: `The "${scheme}:" scheme is blocked by Osei Browser for security.`,
      };
    }
    if (scheme !== 'https' && scheme !== 'http') {
      return {
        kind: 'blocked',
        scheme,
        reason: 'Only HTTPS and HTTP website addresses are permitted.',
      };
    }
    try {
      const parsed = new URL(trimmed);
      if (!parsed.hostname) {
        return { kind: 'invalid', reason: 'Missing hostname.' };
      }
      return {
        kind: 'url',
        url: parsed.toString(),
        isHttps: parsed.protocol === 'https:',
        host: parsed.hostname.replace(/^www\./, ''),
      };
    } catch {
      return { kind: 'invalid', reason: 'Could not parse website address.' };
    }
  }

  if (!trimmed.includes(' ') && DOMAIN_REGEX.test(trimmed)) {
    try {
      const parsed = new URL(`https://${trimmed}`);
      return {
        kind: 'url',
        url: parsed.toString(),
        isHttps: true,
        host: parsed.hostname.replace(/^www\./, ''),
      };
    } catch {
      return { kind: 'invalid', reason: 'Invalid domain name.' };
    }
  }

  const engine = SEARCH_ENGINES.find((e) => e.id === searchEngineId) ?? SEARCH_ENGINES[0];
  const searchUrl = engine.queryTemplate.replace('%s', encodeURIComponent(trimmed));
  return {
    kind: 'search',
    query: trimmed,
    url: searchUrl,
    host: extractHost(searchUrl),
  };
}

export function isSafeHttpUrl(url: string): boolean {
  try {
    const parsed = new URL(url);
    return parsed.protocol === 'https:' || parsed.protocol === 'http:';
  } catch {
    return false;
  }
}

export function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}
