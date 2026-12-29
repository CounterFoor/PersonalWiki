import fsp from 'node:fs/promises';
import path from 'node:path';
import { HttpError } from './errors.mjs';

export const MIME_TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.htm': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.mjs': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.map': 'application/json; charset=utf-8',
  '.txt': 'text/plain; charset=utf-8',
  '.md': 'text/markdown; charset=utf-8',
  '.xml': 'application/xml; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.jpeg': 'image/jpeg',
  '.gif': 'image/gif',
  '.webp': 'image/webp',
  '.avif': 'image/avif',
  '.ico': 'image/x-icon',
  '.wasm': 'application/wasm',
  '.woff': 'font/woff',
  '.woff2': 'font/woff2',
  '.ttf': 'font/ttf',
  '.otf': 'font/otf',
  '.pdf': 'application/pdf',
  '.mp4': 'video/mp4',
  '.webm': 'video/webm',
  '.mp3': 'audio/mpeg',
  '.webmanifest': 'application/manifest+json',
};

const PLACEHOLDER_HTML = `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Plume Cloud</title>
<style>
  body { font-family: system-ui, -apple-system, "Segoe UI", sans-serif; margin: 0; display: grid; place-items: center; min-height: 100vh; background: #f6f7f9; color: #1f2937; }
  main { max-width: 34rem; padding: 2rem; background: #fff; border-radius: 12px; box-shadow: 0 4px 24px rgba(0, 0, 0, .08); }
  h1 { margin-top: 0; font-size: 1.4rem; }
  code { background: #eef0f3; padding: .1rem .35rem; border-radius: 4px; }
</style>
</head>
<body>
<main>
  <h1>Plume Cloud Sync</h1>
  <p>The cloud sync API is running, but the web client has not been installed yet
  (no <code>web/index.html</code> was found).</p>
  <p>API base: <code>/api/v1</code> &middot; Health check: <code>/api/v1/health</code></p>
</main>
</body>
</html>
`;

function isInside(base, target) {
  const rel = path.relative(base, target);
  return rel === '' || (!rel.startsWith('..') && !path.isAbsolute(rel));
}

/**
 * Static file handler for the web client.
 *
 * @param {{ webDir: string }} options
 */
export function createStaticHandler({ webDir }) {
  const root = path.resolve(webDir);

  async function realRoot() {
    try {
      return await fsp.realpath(root);
    } catch {
      return null;
    }
  }

  /** Resolve a normalized URL path (starting with "/") to a regular file inside root. */
  async function resolveFile(urlPath) {
    const abs = path.resolve(root, `.${urlPath}`);
    if (!isInside(root, abs)) {
      throw new HttpError(403, 'forbidden', 'Forbidden path');
    }
    let stats;
    try {
      stats = await fsp.stat(abs);
    } catch {
      return null;
    }
    if (!stats.isFile()) return null;
    // Follow symlinks only when the real target stays inside the real web root.
    const base = await realRoot();
    if (!base) return null;
    let real;
    try {
      real = await fsp.realpath(abs);
    } catch {
      return null;
    }
    if (!isInside(base, real)) {
      throw new HttpError(403, 'forbidden', 'Forbidden path');
    }
    return { realPath: real, stats };
  }

  function sendHtml(req, res, status, html) {
    const body = Buffer.from(html, 'utf8');
    res.writeHead(status, {
      'Content-Type': 'text/html; charset=utf-8',
      'Content-Length': body.length,
      'Cache-Control': 'no-cache',
      'X-Content-Type-Options': 'nosniff',
    });
    if (req.method === 'HEAD') res.end();
    else res.end(body);
  }

  async function sendFile(req, res, file, ext) {
    const body = await fsp.readFile(file.realPath);
    let type = MIME_TYPES[ext];
    if (!type) {
      if (ext === '.html' || ext === '.htm') type = 'text/html; charset=utf-8';
      else type = 'application/octet-stream';
    }
    const isHtml = ext === '.html' || ext === '.htm';
    res.writeHead(200, {
      'Content-Type': type,
      'Content-Length': body.length,
      'Cache-Control': isHtml ? 'no-cache' : 'public, max-age=0, must-revalidate',
      'X-Content-Type-Options': 'nosniff',
    });
    if (req.method === 'HEAD') res.end();
    else res.end(body);
  }

  async function serveIndex(req, res) {
    const indexFile = await resolveFile('/index.html');
    if (indexFile) {
      await sendFile(req, res, indexFile, '.html');
    } else {
      sendHtml(req, res, 200, PLACEHOLDER_HTML);
    }
  }

  return {
    /**
     * Serve a non-API request. Throws HttpError for 400/403/404 responses.
     * @param {import('node:http').IncomingMessage} req
     * @param {import('node:http').ServerResponse} res
     * @param {string} rawPathname percent-encoded pathname from the URL
     */
    async serve(req, res, rawPathname) {
      if (req.method !== 'GET' && req.method !== 'HEAD') {
        throw new HttpError(405, 'method_not_allowed', 'Method not allowed', { Allow: 'GET, HEAD' });
      }

      let decoded;
      try {
        decoded = decodeURIComponent(rawPathname);
      } catch {
        throw new HttpError(400, 'invalid_request', 'Malformed URL path');
      }
      if (decoded.includes('\0')) {
        throw new HttpError(403, 'forbidden', 'Forbidden path');
      }
      // Treat backslashes as separators too, so Windows-style traversal is caught.
      decoded = decoded.replace(/\\/g, '/');
      if (decoded.split('/').includes('..')) {
        throw new HttpError(403, 'forbidden', 'Forbidden path');
      }

      const normalized = path.posix.normalize(decoded.startsWith('/') ? decoded : `/${decoded}`);
      if (!normalized.startsWith('/')) {
        throw new HttpError(403, 'forbidden', 'Forbidden path');
      }

      if (normalized === '/' || normalized === '/index.html') {
        await serveIndex(req, res);
        return;
      }

      const ext = path.posix.extname(normalized).toLowerCase();
      const file = await resolveFile(normalized);
      if (file) {
        await sendFile(req, res, file, ext);
        return;
      }

      if (ext === '') {
        // Unknown extension-less path: SPA fallback to index.html.
        await serveIndex(req, res);
        return;
      }
      throw new HttpError(404, 'not_found', 'Not found');
    },
  };
}
