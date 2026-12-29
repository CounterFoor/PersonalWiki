import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import {
  startServer,
  DEFAULT_DB_PATH,
  DEFAULT_WEB_DIR,
  DEFAULT_TOKEN_TTL_DAYS,
} from './app.mjs';

/**
 * Read the server configuration from environment variables.
 *
 * PLUME_CLOUD_HOST            listen address (default 127.0.0.1)
 * PLUME_CLOUD_PORT            listen port (default 8787)
 * PLUME_CLOUD_DB              SQLite database file (default server/data/plume-cloud.db)
 * PLUME_CLOUD_WEB_DIR         static web client directory (default <repo>/web)
 * PLUME_CLOUD_TOKEN_TTL_DAYS  session lifetime in days (default 30)
 */
export function readConfig(env = process.env) {
  const host = env.PLUME_CLOUD_HOST || '127.0.0.1';

  let port = 8787;
  if (env.PLUME_CLOUD_PORT !== undefined && env.PLUME_CLOUD_PORT !== '') {
    const rawPort = String(env.PLUME_CLOUD_PORT).trim();
    if (!/^\d+$/.test(rawPort) || Number(rawPort) > 65535) {
      throw new Error(`Invalid PLUME_CLOUD_PORT: ${env.PLUME_CLOUD_PORT}`);
    }
    port = Number(rawPort);
  }

  const dbPath = env.PLUME_CLOUD_DB
    ? path.resolve(env.PLUME_CLOUD_DB)
    : DEFAULT_DB_PATH;

  const webDir = env.PLUME_CLOUD_WEB_DIR
    ? path.resolve(env.PLUME_CLOUD_WEB_DIR)
    : DEFAULT_WEB_DIR;

  let tokenTtlDays = DEFAULT_TOKEN_TTL_DAYS;
  if (env.PLUME_CLOUD_TOKEN_TTL_DAYS !== undefined && env.PLUME_CLOUD_TOKEN_TTL_DAYS !== '') {
    const rawDays = String(env.PLUME_CLOUD_TOKEN_TTL_DAYS).trim();
    const days = Number(rawDays);
    if (rawDays === '' || !Number.isFinite(days) || days <= 0) {
      throw new Error(`Invalid PLUME_CLOUD_TOKEN_TTL_DAYS: ${env.PLUME_CLOUD_TOKEN_TTL_DAYS}`);
    }
    tokenTtlDays = days;
  }

  return { host, port, dbPath, webDir, tokenTtlDays };
}

/**
 * Start the server from environment configuration. Resolves once listening.
 */
export async function main(env = process.env) {
  const config = readConfig(env);
  const started = await startServer(config);

  // Startup line only: never log headers, passwords or tokens.
  console.log(
    `[plume-cloud] listening on http://${config.host}:${started.port} ` +
      `(db: ${config.dbPath}, web: ${config.webDir})`,
  );

  let shuttingDown = false;
  const shutdown = () => {
    if (shuttingDown) return;
    shuttingDown = true;
    started.close().then(
      () => process.exit(0),
      () => process.exit(1),
    );
    // Safety net if a client keeps a connection open.
    setTimeout(() => process.exit(0), 3000).unref();
  };
  process.once('SIGINT', shutdown);
  process.once('SIGTERM', shutdown);

  return started;
}

function isDirectRun() {
  if (!process.argv[1]) return false;
  try {
    const entry = fileURLToPath(import.meta.url);
    const invoked = path.resolve(process.argv[1]);
    const a = process.platform === 'win32' ? entry.toLowerCase() : entry;
    const b = process.platform === 'win32' ? invoked.toLowerCase() : invoked;
    if (a === b) return true;
    // Handle invocation through a symlink.
    return fs.realpathSync(entry) === fs.realpathSync(invoked);
  } catch {
    return false;
  }
}

if (isDirectRun()) {
  main().catch((err) => {
    console.error('[plume-cloud] failed to start:', err && err.message ? err.message : err);
    process.exit(1);
  });
}
