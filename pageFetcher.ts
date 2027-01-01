import dns from 'node:dns/promises';
import net from 'node:net';
import { load, type CheerioAPI } from 'cheerio';
import type { AnyNode, Element } from 'domhandler';
import type { PageBlock, PageInlineNode, PageLinkItem, RenderedPage, SearchResultItem } from './src/types';

const MAX_REDIRECTS = 5;
const MAX_BODY_BYTES = 2_500_000;
const FETCH_TIMEOUT_MS = 8000;
const BROWSER_UA =
  'Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36';
const DESKTOP_UA =
  'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36';

export function isPrivateOrBlockedIp(ip: string): boolean {
  const family = net.isIP(ip);
  if (family === 4) {
    const [a, b] = ip.split('.').map(Number);
    if (a === 0 || a === 10 || a === 127) return true;
    if (a === 169 && b === 254) return true;
    if (a === 172 && b >= 16 && b <= 31) return true;
    if (a === 192 && b === 168) return true;
    if (a === 100 && b >= 64 && b <= 127) return true;
    if (a >= 224) return true;
    return false;
  }
  if (family === 6) {
    const normalized = ip.toLowerCase();
    if (normalized === '::1' || normalized === '::') return true;
    if (normalized.startsWith('fc') || normalized.startsWith('fd')) return true;
    if (
      normalized.startsWith('fe8') ||
      normalized.startsWith('fe9') ||
      normalized.startsWith('fea') ||
      normalized.startsWith('feb')
    ) {
      return true;
    }
    if (normalized.startsWith('::ffff:')) {
      const v4 = normalized.slice(7);
      if (net.isIP(v4) === 4) return isPrivateOrBlockedIp(v4);
    }
    return false;
  }
  return true;
}

export function isBlockedHostname(hostname: string): boolean {
  const lower = hostname.toLowerCase();
  return (
    lower === 'localhost' ||
    lower.endsWith('.localhost') ||
    lower.endsWith('.local') ||
    lower.endsWith('.internal') ||
    lower === 'metadata.google.internal'
  );
}

export async function assertSafePublicUrl(rawUrl: string): Promise<URL> {
  const parsed = new URL(rawUrl.trim());
  if (parsed.protocol !== 'https:' && parsed.protocol !== 'http:') {
    throw new Error('Only HTTP and HTTPS URLs are supported.');
  }
  if (isBlockedHostname(parsed.hostname)) {
    throw new Error('Local and private hostnames cannot be fetched.');
  }
  if (net.isIP(parsed.hostname)) {
    if (isPrivateOrBlockedIp(parsed.hostname)) {
      throw new Error('Private IP addresses cannot be fetched.');
    }
  } else {
    const records = await dns.lookup(parsed.hostname, { all: true });
    if (records.length === 0 || records.some((r) => isPrivateOrBlockedIp(r.address))) {
      throw new Error('Resolved IP address is private or unreachable.');
    }
  }
  return parsed;
}

async function readTextWithLimit(response: Response, maxBytes: number): Promise<string> {
  const contentLength = Number(response.headers.get('content-length') ?? 0);
  if (contentLength > maxBytes) {
    throw new Error('This page exceeds the maximum preview size.');
  }
  const reader = response.body?.getReader();
  if (!reader) {
    const text = await response.text();
    return text.slice(0, maxBytes);
  }
  const chunks: Uint8Array[] = [];
  let total = 0;
  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    total += value.byteLength;
    if (total > maxBytes) {
      await reader.cancel().catch(() => undefined);
      break;
    }
    chunks.push(value);
  }
  const merged = new Uint8Array(total > maxBytes ? maxBytes : total);
  let offset = 0;
  for (const chunk of chunks) {
    const remaining = merged.length - offset;
    if (remaining <= 0) break;
    const slice = chunk.length > remaining ? chunk.subarray(0, remaining) : chunk;
    merged.set(slice, offset);
    offset += slice.length;
  }
  return new TextDecoder('utf-8', { fatal: false }).decode(merged);
}

async function fetchWithSafeRedirects(
  startUrl: string,
  userAgent: string
): Promise<{ response: Response; finalUrl: URL }> {
  let current = await assertSafePublicUrl(startUrl);
  for (let hop = 0; hop <= MAX_REDIRECTS; hop++) {
    const response = await fetch(current.toString(), {
      method: 'GET',
      redirect: 'manual',
      signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
      headers: {
        'User-Agent': userAgent,
        Accept: 'text/html,application/xhtml+xml,text/plain;q=0.9,*/*;q=0.5',
        'Accept-Language': 'en-US,en;q=0.9',
      },
    });
    if (response.status >= 300 && response.status < 400) {
      const loc = response.headers.get('location');
      if (!loc) return { response, finalUrl: current };
      const nextUrl = new URL(loc, current).toString();
      current = await assertSafePublicUrl(nextUrl);
      continue;
    }
    return { response, finalUrl: current };
  }
  throw new Error('Too many redirects while loading this website.');
}

function resolveSafeHttpUrl(raw: string | undefined, baseUrl: string): string | undefined {
  if (!raw) return undefined;
  const trimmed = raw.trim();
  if (!trimmed || trimmed.startsWith('#') || /^(javascript|data|vbscript|mailto|tel|file):/i.test(trimmed)) {
    return undefined;
  }
  try {
    const resolved = new URL(trimmed, baseUrl);
    if (resolved.protocol !== 'https:' && resolved.protocol !== 'http:') return undefined;
    return resolved.toString();
  } catch {
    return undefined;
  }
}

function cleanText(raw: string): string {
  return raw.replace(/\s+/g, ' ').trim();
}

function detectSearchQuery(url: URL): string | null {
  const host = url.hostname.toLowerCase().replace(/^www\./, '');
  if (host === 'duckduckgo.com' || host === 'html.duckduckgo.com' || host === 'lite.duckduckgo.com') {
    const q = url.searchParams.get('q');
    return q?.trim() ? q.trim() : null;
  }
  if (host === 'bing.com' && url.pathname.startsWith('/search')) {
    const q = url.searchParams.get('q');
    return q?.trim() ? q.trim() : null;
  }
  if ((host === 'google.com' || host.endsWith('.google.com')) && url.pathname.startsWith('/search')) {
    const q = url.searchParams.get('q');
    return q?.trim() ? q.trim() : null;
  }
  if (host === 'search.brave.com' && url.pathname.startsWith('/search')) {
    const q = url.searchParams.get('q');
    return q?.trim() ? q.trim() : null;
  }
  if (host === 'startpage.com' && url.pathname.includes('/search')) {
    const q = url.searchParams.get('query') ?? url.searchParams.get('q');
    return q?.trim() ? q.trim() : null;
  }
  return null;
}

function decodeBingRedirect(rawHref: string | undefined): string | undefined {
  if (!rawHref) return undefined;
  try {
    const parsed = new URL(rawHref);
    if (parsed.hostname.includes('bing.com') && parsed.pathname.startsWith('/ck/')) {
      const u = parsed.searchParams.get('u');
      if (u && u.startsWith('a1')) {
        const b64 = u.slice(2).replace(/-/g, '+').replace(/_/g, '/');
        const decoded = Buffer.from(b64, 'base64').toString('utf8');
        if (decoded.startsWith('https://') || decoded.startsWith('http://')) {
          return decoded;
        }
      }
    }
    if (parsed.protocol === 'https:' || parsed.protocol === 'http:') return parsed.toString();
  } catch {
    return undefined;
  }
  return undefined;
}

async function fetchSearchPage(requestedUrl: string, query: string): Promise<RenderedPage> {
  const bingUrl = `https://www.bing.com/search?q=${encodeURIComponent(query)}`;
  try {
    const { response, finalUrl } = await fetchWithSafeRedirects(bingUrl, DESKTOP_UA);
    const html = await readTextWithLimit(response, MAX_BODY_BYTES);
    const $ = load(html);
    const results: SearchResultItem[] = [];
    const seen = new Set<string>();

    $('li.b_algo').each((_, el) => {
      if (results.length >= 15) return;
      const anchor = $(el).find('h2 a').first();
      const title = cleanText(anchor.text());
      const decodedUrl = decodeBingRedirect(anchor.attr('href'));
      if (!title || !decodedUrl || seen.has(decodedUrl)) return;
      seen.add(decodedUrl);
      const snippet = cleanText(
        $(el).find('.b_caption p, .b_algoSlug, p').first().text()
      );
      let host = '';
      try {
        host = new URL(decodedUrl).hostname.replace(/^www\./, '');
      } catch {
        host = decodedUrl;
      }
      results.push({ title, url: decodedUrl, host, snippet });
    });

    if (results.length > 0) {
      return {
        kind: 'search',
        requestedUrl,
        finalUrl: finalUrl.toString(),
        host: new URL(requestedUrl).hostname,
        isHttps: requestedUrl.startsWith('https://'),
        status: response.status,
        title: `${query} — Search`,
        description: `${results.length} live web results`,
        navLinks: [],
        blocks: [],
        searchQuery: query,
        searchEngineUsed: 'Bing Web Index',
        searchResults: results,
      };
    }

    return {
      kind: 'error',
      requestedUrl,
      finalUrl: finalUrl.toString(),
      host: new URL(requestedUrl).hostname,
      isHttps: requestedUrl.startsWith('https://'),
      status: response.status,
      title: `${query} — Search`,
      navLinks: [],
      blocks: [],
      searchQuery: query,
      searchResults: [],
      blockedBySite: true,
      error: 'No readable search results were returned for this query. Try opening a website directly or refining your search.',
    };
  } catch (err) {
    return {
      kind: 'error',
      requestedUrl,
      finalUrl: requestedUrl,
      host: new URL(requestedUrl).hostname,
      isHttps: requestedUrl.startsWith('https://'),
      status: null,
      title: `${query} — Search`,
      navLinks: [],
      blocks: [],
      searchQuery: query,
      searchResults: [],
      error: err instanceof Error ? err.message : 'Unable to fetch search results right now.',
    };
  }
}

function extractInlines($: CheerioAPI, container: AnyNode, baseUrl: string): PageInlineNode[] {
  const out: PageInlineNode[] = [];

  const pushText = (node: PageInlineNode) => {
    if (!node.text) return;
    const last = out[out.length - 1];
    if (last && last.type === 'text' && node.type === 'text') {
      last.text += node.text;
    } else {
      out.push(node);
    }
  };

  const walk = (nodes: AnyNode[], style: 'text' | 'bold' | 'italic' | 'code' = 'text') => {
    for (const child of nodes) {
      if (child.type === 'text') {
        const val = (child as { data?: string }).data ?? '';
        const normalized = val.replace(/\s+/g, ' ');
        if (normalized) {
          pushText({ type: style, text: normalized });
        }
        continue;
      }
      if (child.type !== 'tag') continue;
      const el = child as Element;
      const tag = el.tagName.toLowerCase();
      if (['script', 'style', 'noscript', 'svg', 'button', 'input', 'select', 'textarea'].includes(tag)) {
        continue;
      }
      if (tag === 'a') {
        const text = cleanText($(el).text());
        const href = resolveSafeHttpUrl($(el).attr('href'), baseUrl);
        if (text && href) {
          out.push({ type: 'link', text, href });
        } else if (text) {
          pushText({ type: style, text });
        }
        continue;
      }
      if (tag === 'strong' || tag === 'b') {
        walk(el.children, 'bold');
        continue;
      }
      if (tag === 'em' || tag === 'i') {
        walk(el.children, 'italic');
        continue;
      }
      if (tag === 'code' || tag === 'kbd') {
        const text = $(el).text();
        if (text) out.push({ type: 'code', text });
        continue;
      }
      if (tag === 'br') {
        pushText({ type: 'text', text: ' ' });
        continue;
      }
      walk(el.children, style);
    }
  };

  walk((container as Element).children ?? []);

  // Trim leading/trailing whitespace on boundary text nodes
  if (out.length > 0 && out[0].type === 'text') {
    out[0].text = out[0].text.trimStart();
  }
  if (out.length > 0 && out[out.length - 1].type === 'text') {
    out[out.length - 1].text = out[out.length - 1].text.trimEnd();
  }
  return out.filter((n) => n.text.length > 0);
}

function getBestImageSrc($: CheerioAPI, img: Element, baseUrl: string): string | undefined {
  const candidates = [
    $(img).attr('src'),
    $(img).attr('data-src'),
    $(img).attr('data-original'),
  ];
  const srcset = $(img).attr('srcset');
  if (srcset) {
    const first = srcset.split(',')[0]?.trim().split(/\s+/)[0];
    if (first) candidates.unshift(first);
  }
  for (const c of candidates) {
    const resolved = resolveSafeHttpUrl(c, baseUrl);
    if (resolved && !/placeholder|spacer|blank\.|pixel\.|1x1/i.test(resolved)) return resolved;
  }
  return undefined;
}

export async function fetchAndParsePage(rawUrl: string, desktopMode = false): Promise<RenderedPage> {
  let parsed: URL;
  try {
    parsed = new URL(rawUrl.trim());
  } catch {
    return {
      kind: 'error',
      requestedUrl: rawUrl,
      finalUrl: rawUrl,
      host: '',
      isHttps: false,
      status: null,
      title: 'Invalid URL',
      navLinks: [],
      blocks: [],
      searchResults: [],
      error: 'Please enter a valid http:// or https:// website address.',
    };
  }

  // Transparently parse search queries into live web results
  const searchQuery = detectSearchQuery(parsed);
  if (searchQuery) {
    return fetchSearchPage(parsed.toString(), searchQuery);
  }

  try {
    const { response, finalUrl } = await fetchWithSafeRedirects(
      parsed.toString(),
      desktopMode ? DESKTOP_UA : BROWSER_UA
    );
    const finalUrlStr = finalUrl.toString();
    const contentType = (response.headers.get('content-type') ?? '').toLowerCase();
    const host = finalUrl.hostname;
    const isHttps = finalUrl.protocol === 'https:';

    if (response.status === 401 || response.status === 403 || response.status === 429) {
      return {
        kind: 'error',
        requestedUrl: rawUrl,
        finalUrl: finalUrlStr,
        host,
        isHttps,
        status: response.status,
        title: host,
        navLinks: [],
        blocks: [],
        searchResults: [],
        blockedBySite: true,
        error: `${host} declined automated server access (HTTP ${response.status}). Sites using bot verification require opening directly in a browser window.`,
      };
    }

    if (contentType.includes('text/plain')) {
      const text = await readTextWithLimit(response, MAX_BODY_BYTES);
      return {
        kind: 'page',
        requestedUrl: rawUrl,
        finalUrl: finalUrlStr,
        host,
        isHttps,
        status: response.status,
        title: host,
        navLinks: [],
        blocks: [{ type: 'code', text: text.slice(0, 50_000) }],
        searchResults: [],
      };
    }

    if (contentType && !contentType.includes('text/html') && !contentType.includes('application/xhtml+xml')) {
      return {
        kind: 'error',
        requestedUrl: rawUrl,
        finalUrl: finalUrlStr,
        host,
        isHttps,
        status: response.status,
        title: host,
        navLinks: [],
        blocks: [],
        searchResults: [],
        blockedBySite: true,
        error: `This link points to a ${contentType.split(';')[0]} resource rather than a webpage.`,
      };
    }

    const html = await readTextWithLimit(response, MAX_BODY_BYTES);
    const $ = load(html);

    const rawTitle =
      cleanText($('meta[property="og:title"]').attr('content') ?? '') ||
      cleanText($('title').first().text()) ||
      host;

    if (/just a moment|attention required|verify you are human/i.test(rawTitle) && html.length < 30_000) {
      return {
        kind: 'error',
        requestedUrl: rawUrl,
        finalUrl: finalUrlStr,
        host,
        isHttps,
        status: response.status,
        title: host,
        navLinks: [],
        blocks: [],
        searchResults: [],
        blockedBySite: true,
        error: `${host} is protected by a browser verification check. Open it directly in a browser tab.`,
      };
    }

    const description =
      cleanText($('meta[property="og:description"]').attr('content') ?? '') ||
      cleanText($('meta[name="description"]').attr('content') ?? '') ||
      undefined;
    const siteName = cleanText($('meta[property="og:site_name"]').attr('content') ?? '') || undefined;
    const heroImageUrl = resolveSafeHttpUrl($('meta[property="og:image"]').attr('content'), finalUrlStr);
    const faviconUrl =
      resolveSafeHttpUrl(
        $('link[rel="icon"], link[rel="shortcut icon"], link[rel="apple-touch-icon"]').first().attr('href'),
        finalUrlStr
      ) ?? `${finalUrl.origin}/favicon.ico`;

    // Collect concise top nav links before stripping chrome
    const navLinks: PageLinkItem[] = [];
    const seenNav = new Set<string>();
    $('header nav a, nav a, header a').each((_, el) => {
      if (navLinks.length >= 10) return;
      const text = cleanText($(el).text());
      const href = resolveSafeHttpUrl($(el).attr('href'), finalUrlStr);
      if (!text || text.length > 28 || text.length < 2 || !href || seenNav.has(href)) return;
      if (/sign in|log in|skip to|menu|close/i.test(text)) return;
      seenNav.add(href);
      navLinks.push({ text, href });
    });

    // Remove unsafe / noisy tags
    $('script, style, noscript, template, svg, iframe, object, embed, canvas, [aria-hidden="true"], .cookie, .consent, #cookie-banner').remove();

    const mainRoot =
      $('article').length === 1
        ? $('article').first()
        : $('main').length > 0
          ? $('main').first()
          : $('[role="main"]').length > 0
            ? $('[role="main"]').first()
            : $('body');

    const blocks: PageBlock[] = [];
    const seenText = new Set<string>();
    const seenCardHref = new Set<string>();

    const recordTextBlock = (key: string): boolean => {
      const normalized = key.toLowerCase().slice(0, 120);
      if (!normalized || seenText.has(normalized)) return false;
      seenText.add(normalized);
      return true;
    };

    const visit = (container: Element) => {
      if (blocks.length >= 110) return;
      for (const child of container.children ?? []) {
        if (blocks.length >= 110) return;
        if (child.type !== 'tag') continue;
        const el = child as Element;
        const tag = el.tagName.toLowerCase();

        if (['footer', 'form'].includes(tag) && blocks.length > 6) continue;

        if (tag === 'h1' || tag === 'h2' || tag === 'h3' || tag === 'h4') {
          const text = cleanText($(el).text());
          const innerLink = $(el).find('a').first();
          const outerLink = $(el).closest('a');
          const link = innerLink.length ? innerLink : outerLink;
          const href = link.length ? resolveSafeHttpUrl(link.attr('href'), finalUrlStr) : undefined;
          if (text && recordTextBlock(text)) {
            if (href && tag !== 'h1') {
              const parentText = cleanText($(el).parent().find('p').first().text());
              const imgEl = $(el).closest('article, section, li, div').find('img').first()[0];
              const imgSrc = imgEl ? getBestImageSrc($, imgEl, finalUrlStr) : undefined;
              if (!seenCardHref.has(href)) {
                seenCardHref.add(href);
                blocks.push({
                  type: 'linkCard',
                  title: text,
                  href,
                  description: parentText && parentText !== text ? parentText.slice(0, 220) : undefined,
                  image: imgSrc,
                  host: new URL(href).hostname.replace(/^www\./, ''),
                });
                continue;
              }
            }
            const level = Number(tag.slice(1)) as 1 | 2 | 3 | 4;
            blocks.push({ type: 'heading', level, text });
          }
          continue;
        }

        if (tag === 'p') {
          const inlines = extractInlines($, el, finalUrlStr);
          const full = cleanText(inlines.map((i) => i.text).join(''));
          if (full.length >= 18 && recordTextBlock(full)) {
            blocks.push({ type: 'paragraph', inlines });
          }
          continue;
        }

        if (tag === 'blockquote') {
          const text = cleanText($(el).text());
          if (text.length >= 12 && recordTextBlock(text)) {
            blocks.push({ type: 'blockquote', text });
          }
          continue;
        }

        if (tag === 'pre') {
          const text = $(el).text().trim();
          if (text.length >= 4) {
            blocks.push({ type: 'code', text: text.slice(0, 4000) });
          }
          continue;
        }

        if (tag === 'ul' || tag === 'ol') {
          const items: PageInlineNode[][] = [];
          $(el)
            .children('li')
            .each((_, li) => {
              if (items.length >= 25) return;
              const inlines = extractInlines($, li, finalUrlStr);
              const t = cleanText(inlines.map((n) => n.text).join(''));
              if (t.length >= 2) items.push(inlines);
            });
          if (items.length > 0) {
            blocks.push({ type: 'list', ordered: tag === 'ol', items });
          }
          continue;
        }

        if (tag === 'img') {
          const src = getBestImageSrc($, el, finalUrlStr);
          const alt = cleanText($(el).attr('alt') ?? '');
          const w = Number($(el).attr('width') ?? 0);
          const h = Number($(el).attr('height') ?? 0);
          if (src && (w === 0 || w >= 120) && (h === 0 || h >= 80)) {
            blocks.push({ type: 'image', src, alt });
          }
          continue;
        }

        if (tag === 'figure') {
          const img = $(el).find('img').first()[0];
          if (img) {
            const src = getBestImageSrc($, img, finalUrlStr);
            const alt = cleanText($(el).find('figcaption').text() || $(img).attr('alt') || '');
            if (src) {
              blocks.push({ type: 'image', src, alt });
            }
          }
          continue;
        }

        visit(el);
      }
    };

    const rootNode = mainRoot.get(0);
    if (rootNode && rootNode.type === 'tag') {
      visit(rootNode as Element);
    }

    // Add prominent portal/homepage links when a page is mostly cards/tiles (like wikipedia.org)
    if (blocks.length < 4) {
      $('a').each((_, el) => {
        if (blocks.length >= 24) return;
        const text = cleanText($(el).text());
        const href = resolveSafeHttpUrl($(el).attr('href'), finalUrlStr);
        if (!text || text.length < 4 || text.length > 90 || !href || seenCardHref.has(href)) return;
        seenCardHref.add(href);
        blocks.push({
          type: 'linkCard',
          title: text,
          href,
          host: new URL(href).hostname.replace(/^www\./, ''),
        });
      });
    }

    return {
      kind: 'page',
      requestedUrl: rawUrl,
      finalUrl: finalUrlStr,
      host,
      isHttps,
      status: response.status,
      title: rawTitle,
      siteName,
      description,
      faviconUrl,
      heroImageUrl,
      navLinks,
      blocks,
      searchResults: [],
    };
  } catch (err) {
    const message = err instanceof Error ? err.message : 'Unable to load this website.';
    return {
      kind: 'error',
      requestedUrl: rawUrl,
      finalUrl: parsed.toString(),
      host: parsed.hostname,
      isHttps: parsed.protocol === 'https:',
      status: null,
      title: parsed.hostname,
      navLinks: [],
      blocks: [],
      searchResults: [],
      error: message,
    };
  }
}
