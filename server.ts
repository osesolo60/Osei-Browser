import express from 'express';
import dns from 'node:dns/promises';
import fs from 'node:fs';
import net from 'node:net';
import path from 'node:path';
import JSZip from 'jszip';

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

function isPrivateOrBlockedIp(ip: string): boolean {
  const family = net.isIP(ip);
  if (family === 4) {
    const parts = ip.split('.').map(Number);
    const [a, b] = parts;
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
    if (normalized.startsWith('fe8') || normalized.startsWith('fe9') || normalized.startsWith('fea') || normalized.startsWith('feb')) {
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

function isBlockedHostname(hostname: string): boolean {
  const lower = hostname.toLowerCase();
  return (
    lower === 'localhost' ||
    lower.endsWith('.localhost') ||
    lower.endsWith('.local') ||
    lower.endsWith('.internal') ||
    lower === 'metadata.google.internal'
  );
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
