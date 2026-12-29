import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import http from 'node:http';
import os from 'node:os';
import path from 'node:path';
import { withServer, registerUser } from '../test-support/helpers.mjs';

const INDEX_HTML = '<!doctype html><html><body><h1>Plume Test Index</h1></body></html>';

function makeWebDir() {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'plume-cloud-web-'));
  const webDir = path.join(dir, 'web');
  fs.mkdirSync(path.join(webDir, 'assets'), { recursive: true });
  fs.mkdirSync(path.join(webDir, 'nested'), { recursive: true });
  fs.writeFileSync(path.join(webDir, 'index.html'), INDEX_HTML);
  fs.writeFileSync(path.join(webDir, 'app.js'), "console.log('plume app');\n");
  fs.writeFileSync(path.join(webDir, 'style.css'), 'body{color:#123456}\n');
  fs.writeFileSync(path.join(webDir, 'data.json'), '{"a":1}\n');
  fs.writeFileSync(path.join(webDir, 'assets', 'logo.svg'), '<svg xmlns="http://www.w3.org/2000/svg"></svg>\n');
  fs.writeFileSync(path.join(webDir, 'nested', 'deep.html'), '<p>deep page</p>');
  // A secret placed OUTSIDE the web root; traversal must never reach it.
  fs.writeFileSync(path.join(dir, 'secret.txt'), 'TOP SECRET CONTENT');
  return { dir, webDir };
}

/** Send a raw request line path (fetch/URL would normalize `..` before sending). */
function rawRequest(srv, rawPath, method = 'GET') {
  return new Promise((resolve, reject) => {
    const req = http.request(
      { host: '127.0.0.1', port: srv.port, method, path: rawPath, headers: { Host: `127.0.0.1:${srv.port}` } },
      (res) => {
        const chunks = [];
        res.on('data', (c) => chunks.push(c));
        res.on('end', () => {
          resolve({ status: res.statusCode, text: Buffer.concat(chunks).toString('utf8'), headers: res.headers });
        });
      },
    );
    req.on('error', reject);
    req.end();
  });
}

test('static: serves index.html at /, correct MIME types, and HEAD without a body', async () => {
  const { dir, webDir } = makeWebDir();
  try {
    await withServer({ webDir }, async (srv) => {
      const index = await srv.request('GET', '/');
      assert.equal(index.status, 200);
      assert.equal(index.headers.get('content-type'), 'text/html; charset=utf-8');
      assert.equal(index.text, INDEX_HTML);

      const head = await srv.request('HEAD', '/');
      assert.equal(head.status, 200);
      assert.equal(head.text, '');
      assert.equal(Number(head.headers.get('content-length')), Buffer.byteLength(INDEX_HTML));

      const directIndex = await srv.request('GET', '/index.html');
      assert.equal(directIndex.status, 200);
      assert.equal(directIndex.text, INDEX_HTML);

      const js = await srv.request('GET', '/app.js');
      assert.equal(js.status, 200);
      assert.equal(js.headers.get('content-type'), 'text/javascript; charset=utf-8');
      assert.equal(js.text, "console.log('plume app');\n");

      // Query strings do not change which file is served.
      const jsQuery = await srv.request('GET', '/app.js?v=2');
      assert.equal(jsQuery.status, 200);
      assert.equal(jsQuery.headers.get('content-type'), 'text/javascript; charset=utf-8');

      const css = await srv.request('GET', '/style.css');
      assert.equal(css.status, 200);
      assert.equal(css.headers.get('content-type'), 'text/css; charset=utf-8');
      assert.equal(css.text, 'body{color:#123456}\n');

      const svg = await srv.request('GET', '/assets/logo.svg');
      assert.equal(svg.status, 200);
      assert.equal(svg.headers.get('content-type'), 'image/svg+xml');

      const json = await srv.request('GET', '/data.json');
      assert.equal(json.status, 200);
      assert.equal(json.headers.get('content-type'), 'application/json; charset=utf-8');
      assert.deepEqual(json.json, { a: 1 });

      const nested = await srv.request('GET', '/nested/deep.html');
      assert.equal(nested.status, 200);
      assert.equal(nested.headers.get('content-type'), 'text/html; charset=utf-8');
      assert.equal(nested.text, '<p>deep page</p>');
    });
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

test('static: extension-less unknown paths fall back to index.html, missing assets return 404', async () => {
  const { dir, webDir } = makeWebDir();
  try {
    await withServer({ webDir }, async (srv) => {
      for (const p of ['/notes', '/notes/123/editor', '/settings/profile', '/nested/deep']) {
        const res = await srv.request('GET', p);
        assert.equal(res.status, 200, `SPA fallback for ${p}`);
        assert.equal(res.headers.get('content-type'), 'text/html; charset=utf-8');
        assert.equal(res.text, INDEX_HTML);
      }
      for (const p of ['/missing.js', '/assets/missing.png', '/nested/missing.css', '/app.js/nope.txt']) {
        const res = await srv.request('GET', p);
        assert.equal(res.status, 404, `missing asset ${p}`);
        assert.equal(res.headers.get('content-type'), 'application/json; charset=utf-8');
        assert.equal(res.json.error.code, 'not_found');
      }
    });
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

test('static: path traversal attempts are refused and never leak files outside webDir', async () => {
  const { dir, webDir } = makeWebDir();
  try {
    await withServer({ webDir }, async (srv) => {
      const attempts = [
        '/%2e%2e/secret.txt',
        '/%2e%2e%2fsecret.txt',
        '/assets/%2e%2e/%2e%2e/secret.txt',
        '/..%5csecret.txt',
        '/%2e%2e%5csecret.txt',
        '/nested/..%2f..%2fsecret.txt',
        '/%00secret.txt',
        '/%2e%2e/%2e%2e/%2e%2e/Windows/win.ini',
      ];
      for (const p of attempts) {
        const res = await srv.request('GET', p);
        assert.ok([400, 403, 404].includes(res.status), `${p} -> ${res.status}`);
        assert.ok(!res.text.includes('TOP SECRET'), `${p} leaked secret content`);
        if (res.status === 403) {
          assert.equal(res.json.error.code, 'forbidden');
        } else {
          assert.ok(res.status === 400 || res.status === 404, `${p} should be refused`);
        }
      }
      // The WHATWG URL parser already folds plain `%2e%2e` segments into the
      // root (`/secret.txt`), so those requests stay inside webDir and get a
      // plain 404. The encoded forms that survive URL parsing are refused by
      // our own handler with 403.
      for (const p of ['/%2e%2e/secret.txt', '/assets/%2e%2e/%2e%2e/secret.txt']) {
        const res = await srv.request('GET', p);
        assert.equal(res.status, 404, `${p} is normalized into the web root`);
        assert.equal(res.json.error.code, 'not_found');
        assert.ok(!res.text.includes('TOP SECRET'));
      }
      for (const p of ['/%2e%2e%2fsecret.txt', '/..%5csecret.txt', '/%2e%2e%5csecret.txt', '/%00secret.txt']) {
        const res = await srv.request('GET', p);
        assert.equal(res.status, 403, `${p}`);
        assert.equal(res.json.error.code, 'forbidden');
      }

      // A malformed percent-encoding is a bad request.
      const malformed = await srv.request('GET', '/%E0%A4%A');
      assert.equal(malformed.status, 400);
      assert.equal(malformed.json.error.code, 'invalid_request');

      // A raw request line with `..` is URL-normalized to a path inside the
      // web root (/secret.txt, which does not exist there) → 404, not the parent file.
      const raw = await rawRequest(srv, '/../secret.txt');
      assert.equal(raw.status, 404);
      assert.ok(!raw.text.includes('TOP SECRET'));

      const rawEncoded = await rawRequest(srv, '/%2e%2e/secret.txt');
      // URL parsing normalizes the dot segments before our handler sees it.
      assert.equal(rawEncoded.status, 404);
      assert.ok(!rawEncoded.text.includes('TOP SECRET'));

      // Double-encoded traversal stays a literal filename and is not decoded twice.
      const doubleEncoded = await srv.request('GET', '/%252e%252e/secret.txt');
      assert.ok([403, 404].includes(doubleEncoded.status));
      assert.ok(!doubleEncoded.text.includes('TOP SECRET'));

      // The normal web root still works after all those attempts.
      const ok = await srv.request('GET', '/');
      assert.equal(ok.status, 200);
      assert.equal(ok.text, INDEX_HTML);
    });
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

test('static: a symlink inside webDir that points outside is refused', async (t) => {
  const { dir, webDir } = makeWebDir();
  try {
    const linkPath = path.join(webDir, 'link.txt');
    try {
      fs.symlinkSync(path.join(dir, 'secret.txt'), linkPath, 'file');
    } catch (err) {
      // Windows without Developer Mode / admin rights cannot create symlinks.
      t.diagnostic(`symlink not supported here: ${err.code || err.message}`);
      return;
    }
    await withServer({ webDir }, async (srv) => {
      const res = await srv.request('GET', '/link.txt');
      assert.equal(res.status, 403);
      assert.equal(res.json.error.code, 'forbidden');
      assert.ok(!res.text.includes('TOP SECRET'));
    });
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

test('static: non-GET/HEAD methods are rejected with 405 JSON', async () => {
  const { dir, webDir } = makeWebDir();
  try {
    await withServer({ webDir }, async (srv) => {
      for (const method of ['POST', 'PUT', 'DELETE', 'PATCH']) {
        const res = await srv.request(method, '/', { body: method === 'POST' ? {} : undefined });
        assert.equal(res.status, 405, method);
        assert.equal(res.headers.get('content-type'), 'application/json; charset=utf-8');
        assert.equal(res.json.error.code, 'method_not_allowed');
        assert.equal(res.headers.get('allow'), 'GET, HEAD');
      }
      const onAsset = await srv.request('DELETE', '/app.js');
      assert.equal(onAsset.status, 405);
      assert.equal(onAsset.json.error.code, 'method_not_allowed');
    });
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

test('static: API routes take precedence over the web directory', async () => {
  const { dir, webDir } = makeWebDir();
  try {
    await withServer({ webDir }, async (srv) => {
      const health = await srv.request('GET', '/api/v1/health');
      assert.equal(health.status, 200);
      assert.equal(health.json.service, 'plume-cloud');
      const reg = await registerUser(srv, 'precedence');
      assert.match(reg.token, /^[0-9a-f]{64}$/);
      // A non-API path that starts with /api-ish text still reaches static.
      const notApi = await srv.request('GET', '/apix');
      assert.equal(notApi.status, 200);
      assert.equal(notApi.text, INDEX_HTML);
    });
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

test('static: missing web directory serves a placeholder instead of crashing', async () => {
  // Default helper webDir does not exist on disk.
  await withServer(async (srv) => {
    const root = await srv.request('GET', '/');
    assert.equal(root.status, 200);
    assert.equal(root.headers.get('content-type'), 'text/html; charset=utf-8');
    assert.ok(root.text.includes('Plume Cloud'));
    assert.ok(root.text.toLowerCase().includes('web client'));

    const spa = await srv.request('GET', '/notes/42');
    assert.equal(spa.status, 200);
    assert.equal(spa.text, root.text);

    const head = await srv.request('HEAD', '/');
    assert.equal(head.status, 200);
    assert.equal(head.text, '');

    // Missing assets with an extension are still 404.
    const asset = await srv.request('GET', '/app.js');
    assert.equal(asset.status, 404);
    assert.equal(asset.json.error.code, 'not_found');

    // The API still works.
    const health = await srv.request('GET', '/api/v1/health');
    assert.equal(health.status, 200);
  });
});

test('static: a web directory without index.html serves a placeholder at / and still serves assets', async () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'plume-cloud-web-noindex-'));
  const webDir = path.join(dir, 'web');
  fs.mkdirSync(webDir, { recursive: true });
  fs.writeFileSync(path.join(webDir, 'app.js'), 'export {};\n');
  try {
    await withServer({ webDir }, async (srv) => {
      const root = await srv.request('GET', '/');
      assert.equal(root.status, 200);
      assert.ok(root.text.includes('Plume Cloud'));
      const spa = await srv.request('GET', '/some/route');
      assert.equal(spa.status, 200);
      assert.equal(spa.text, root.text);
      const js = await srv.request('GET', '/app.js');
      assert.equal(js.status, 200);
      assert.equal(js.text, 'export {};\n');
      const missing = await srv.request('GET', '/missing.css');
      assert.equal(missing.status, 404);
    });
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});
