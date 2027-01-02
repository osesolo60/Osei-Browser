import express from 'express';
import dns from 'node:dns/promises';
import fs from 'node:fs';
import net from 'node:net';
import path from 'node:path';
import JSZip from 'jszip';
import { fetchAndParsePage, isBlockedHostname, isPrivateOrBlockedIp } from './pageFetcher.ts';
import { GroqServiceError, runGroqChat } from './groqService.ts';
import type { AiModeTask, AiPageContext } from './src/types';

const PORT = 3000;
const ANDROID_ROOT = path.resolve(process.cwd(), 'android-project');
const DIST_DIR = path.resolve(process.cwd(), 'dist');

interface ProjectFileEntry {
  path: string;
  size: number;
  lines: number;
  category: string;
  isBinary?: boolean;
}

const BINARY_EXTENSIONS = new Set(['.jar', '.png', '.jpg', '.jpeg', '.webp', '.ico', '.jks', '.keystore', '.zip', '.apk', '.aab']);

function isBinaryFile(relPath: string): boolean {
  const ext = path.extname(relPath).toLowerCase();
  return BINARY_EXTENSIONS.has(ext);
}

function categorizeFile(relPath: string): string {
  if (relPath.startsWith('.github/')) return 'CI / GitHub Actions';
  if (relPath.includes('/src/test/')) return 'Unit Tests';
  if (relPath.includes('/src/androidTest/')) return 'Database Tests';
  if (
    relPath === 'gradlew' ||
    relPath === 'gradlew.bat' ||
    relPath.startsWith('gradle/') ||
    relPath.endsWith('.kts') ||
    relPath.endsWith('.toml') ||
    relPath.endsWith('.properties') ||
    relPath.endsWith('.pro')
  ) {
    return 'Gradle & Config';
  }
  if (relPath.includes('/res/') || relPath.endsWith('AndroidManifest.xml')) return 'Manifest & Resources';
  if (relPath.includes('/security/')) return 'Security';
  if (relPath.includes('/browser/')) return 'Browser Engine';
  if (relPath.includes('/database/') || relPath.includes('/repository/')) return 'Database & Repo';
  if (relPath.includes('/downloads/')) return 'Downloads';
  if (relPath.includes('/settings/')) return 'Settings';
  if (relPath.includes('/components/') || relPath.includes('/ui/') || relPath.includes('/navigation/')) return 'Compose UI';
  if (relPath.endsWith('.md')) return 'Documentation';
  return 'Core & App';
}

function collectAndroidFiles(dir: string, acc: ProjectFileEntry[] = []): ProjectFileEntry[] {
  if (!fs.existsSync(dir)) return acc;
  const entries = fs.readdirSync(dir, { withFileTypes: true });
  for (const entry of entries) {
    if (entry.name.startsWith('.') && entry.name !== '.github') continue;
    const fullPath = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      collectAndroidFiles(fullPath, acc);
    } else if (entry.isFile()) {
      const rel = path.relative(ANDROID_ROOT, fullPath).split(path.sep).join('/');
      const stat = fs.statSync(fullPath);
      const binary = isBinaryFile(rel);
      const lines = binary ? 0 : fs.readFileSync(fullPath, 'utf8').split(/\r?\n/).length;
      acc.push({
        path: rel,
        size: stat.size,
        lines,
        category: categorizeFile(rel),
        ...(binary ? { isBinary: true } : {}),
      });
    }
  }
  return acc.sort((a, b) => a.path.localeCompare(b.path));
}


async function startServer() {
  const app = express();
  app.disable('x-powered-by');
  app.use(express.json());

  // Real listing of Android project source files on disk
  app.get('/api/android-files', (_req, res) => {
    try {
      const files = collectAndroidFiles(ANDROID_ROOT);
      const totalLines = files.reduce((sum, f) => sum + f.lines, 0);
      const totalBytes = files.reduce((sum, f) => sum + f.size, 0);
      res.setHeader('Cache-Control', 'no-store, no-cache, must-revalidate, proxy-revalidate');
      res.setHeader('Pragma', 'no-cache');
      res.setHeader('Expires', '0');
      res.json({
        root: 'android-project',
        packageName: 'com.osei.browser',
        fileCount: files.length,
        totalLines,
        totalBytes,
        files,
      });
    } catch {
      res.status(500).json({ error: 'Failed to read Android project files.' });
    }
  });

  // Safe path-confined reader for a single Android project file
  app.get('/api/android-file', (req, res) => {
    const rawPath = req.query.path;
    if (typeof rawPath !== 'string' || !rawPath.trim() || rawPath.includes('\0')) {
      res.status(400).json({ error: 'Missing or invalid file path.' });
      return;
    }

    const resolved = path.resolve(ANDROID_ROOT, rawPath);
    if (!resolved.startsWith(ANDROID_ROOT + path.sep)) {
      res.status(403).json({ error: 'Access outside the Android project directory is denied.' });
      return;
    }

    try {
      const realRoot = fs.realpathSync(ANDROID_ROOT);
      const realTarget = fs.realpathSync(resolved);
      if (!realTarget.startsWith(realRoot + path.sep)) {
        res.status(403).json({ error: 'Invalid file location.' });
        return;
      }
      const stat = fs.statSync(realTarget);
      if (!stat.isFile()) {
        res.status(404).json({ error: 'Requested path is not a file.' });
        return;
      }
      const rel = path.relative(realRoot, realTarget).split(path.sep).join('/');
      if (isBinaryFile(rel)) {
        res.json({
          path: rel,
          size: stat.size,
          lines: 0,
          isBinary: true,
          content: `Binary file (${stat.size.toLocaleString()} bytes) — included intact inside the downloadable project ZIP archive.\n\nFile: ${rel}`,
        });
        return;
      }
      const content = fs.readFileSync(realTarget, 'utf8');
      res.setHeader('Cache-Control', 'no-store, no-cache, must-revalidate, proxy-revalidate');
      res.setHeader('Pragma', 'no-cache');
      res.setHeader('Expires', '0');
      res.json({
        path: rel,
        size: stat.size,
        lines: content.split(/\r?\n/).length,
        content,
      });
    } catch {
      res.status(404).json({ error: 'File not found.' });
    }
  });

  // Real ZIP archive generation of the entire Android project
  app.get('/api/download-project', async (_req, res) => {
    try {
      const files = collectAndroidFiles(ANDROID_ROOT);
      const zip = new JSZip();
      const folder = zip.folder('OseiBrowser-Android');
      if (!folder) {
        res.status(500).json({ error: 'Could not initialize archive.' });
        return;
      }
      for (const file of files) {
        const fullPath = path.resolve(ANDROID_ROOT, file.path);
        if (!fullPath.startsWith(ANDROID_ROOT + path.sep)) continue;
        const buffer = fs.readFileSync(fullPath);
        folder.file(file.path, buffer, file.path === 'gradlew' ? { unixPermissions: 0o755 } : undefined);
      }
      const archive = await zip.generateAsync({
        type: 'nodebuffer',
        platform: 'UNIX',
        compression: 'DEFLATE',
        compressionOptions: { level: 6 },
      });
      res.setHeader('Cache-Control', 'no-store, no-cache, must-revalidate, proxy-revalidate');
      res.setHeader('Pragma', 'no-cache');
      res.setHeader('Expires', '0');
      res.setHeader('Content-Type', 'application/zip');
      res.setHeader('Content-Disposition', 'attachment; filename="OseiBrowser-Android.zip"');
      res.setHeader('Content-Length', String(archive.length));
      res.send(archive);
    } catch {
      res.status(500).json({ error: 'Failed to generate ZIP archive.' });
    }
  });

  // Real SSRF-hardened URL & HTTP/HTTPS framing/security header check
  app.get('/api/inspect-url', async (req, res) => {
    const rawUrl = req.query.url;
    if (typeof rawUrl !== 'string' || !rawUrl.trim()) {
      res.status(400).json({ error: 'Provide a URL to inspect.' });
      return;
    }

    let parsed: URL;
    try {
      parsed = new URL(rawUrl.trim());
    } catch {
      res.status(400).json({ error: 'Invalid URL format.' });
      return;
    }

    if (parsed.protocol !== 'https:' && parsed.protocol !== 'http:') {
      res.status(400).json({ error: 'Only HTTP and HTTPS URLs are supported.' });
      return;
    }

    if (isBlockedHostname(parsed.hostname)) {
      res.status(403).json({ error: 'Local and private hostnames cannot be inspected.' });
      return;
    }

    try {
      if (net.isIP(parsed.hostname)) {
        if (isPrivateOrBlockedIp(parsed.hostname)) {
          res.status(403).json({ error: 'Private IP addresses cannot be inspected.' });
          return;
        }
      } else {
        const records = await dns.lookup(parsed.hostname, { all: true });
        if (records.length === 0 || records.some((r) => isPrivateOrBlockedIp(r.address))) {
          res.status(403).json({ error: 'Resolved IP address is private or unreachable.' });
          return;
        }
      }

      const response = await fetch(parsed.toString(), {
        method: 'HEAD',
        redirect: 'manual',
        signal: AbortSignal.timeout(4500),
        headers: {
          'User-Agent': 'OseiBrowserInspector/1.0',
        },
      });

      const hsts = response.headers.get('strict-transport-security');
      const location = response.headers.get('location');
      const contentType = response.headers.get('content-type');

      res.json({
        url: parsed.toString(),
        host: parsed.hostname,
        isHttps: parsed.protocol === 'https:',
        reachable: true,
        status: response.status,
        redirectLocation: location,
        hstsEnabled: Boolean(hsts),
        contentType,
      });
    } catch (err) {
      const message = err instanceof Error ? err.message : 'Connection failed.';
      res.json({
        url: parsed.toString(),
        host: parsed.hostname,
        isHttps: parsed.protocol === 'https:',
        reachable: false,
        status: null,
        redirectLocation: null,
        hstsEnabled: false,
        contentType: null,
        error: message,
      });
    }
  });

  // Live SSRF-hardened webpage & search result reader (no iframe, no raw HTML injection)
  app.get('/api/fetch-page', async (req, res) => {
    const rawUrl = req.query.url;
    const desktop = req.query.desktop === '1';
    if (typeof rawUrl !== 'string' || !rawUrl.trim()) {
      res.status(400).json({ error: 'Provide a URL to load.' });
      return;
    }
    const page = await fetchAndParsePage(rawUrl, desktop);
    res.json(page);
  });

  // AI Mode endpoint powered by Groq Chat Completions (server-side GROQ_API_KEY only)
  const ALLOWED_AI_MODES = new Set<AiModeTask>(['chat', 'summarize', 'explain', 'write']);

  app.post('/api/ai-search', async (req, res) => {
    const query = typeof req.body?.query === 'string' ? req.body.query.trim() : '';
    const rawMode = typeof req.body?.mode === 'string' ? req.body.mode : 'chat';
    const mode: AiModeTask = ALLOWED_AI_MODES.has(rawMode as AiModeTask)
      ? (rawMode as AiModeTask)
      : 'chat';

    const history = Array.isArray(req.body?.history)
      ? req.body.history
          .filter(
            (item: unknown): item is { question: string; answer?: string } =>
              typeof item === 'object' &&
              item !== null &&
              typeof (item as { question?: unknown }).question === 'string'
          )
          .slice(-6)
          .map((item: { question: string; answer?: string }) => ({
            question: item.question.slice(0, 4000),
            answer: typeof item.answer === 'string' ? item.answer.slice(0, 4000) : undefined,
          }))
      : [];

    let pageContext: AiPageContext | undefined;
    if (typeof req.body?.pageContext === 'object' && req.body.pageContext !== null) {
      const rawCtx = req.body.pageContext as Record<string, unknown>;
      const text = typeof rawCtx.text === 'string' ? rawCtx.text.trim() : '';
      if (text) {
        pageContext = {
          title: typeof rawCtx.title === 'string' ? rawCtx.title.slice(0, 200) : '',
          url: typeof rawCtx.url === 'string' ? rawCtx.url.slice(0, 500) : '',
          text: text.slice(0, 12000),
        };
      }
    }

    if (!query) {
      res.status(400).json({ error: 'Enter or speak a question for AI Mode.' });
      return;
    }

    if (query.length > 4000) {
      res.status(400).json({ error: 'Prompt is too long (maximum 4,000 characters).' });
      return;
    }

    try {
      const result = await runGroqChat({ query, history, mode, pageContext });
      res.json(result);
    } catch (err) {
      if (err instanceof GroqServiceError) {
        res.status(err.statusCode).json({ error: err.message });
        return;
      }
      res.status(502).json({
        error: 'AI Mode could not reach Groq right now. Please try again.',
      });
    }
  });

  if (process.env.NODE_ENV === 'production') {
    app.use(express.static(DIST_DIR));
    app.get('*', (_req, res) => {
      res.sendFile(path.join(DIST_DIR, 'index.html'));
    });
  } else {
    const { createServer: createViteServer } = await import('vite');
    const vite = await createViteServer({
      server: { middlewareMode: true },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  }

  app.listen(PORT, '0.0.0.0', () => {
    console.log(`Osei Browser server running on http://localhost:${PORT}`);
  });
}

startServer();
