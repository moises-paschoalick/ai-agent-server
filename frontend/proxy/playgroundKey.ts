// Key the dev server's proxy adds to /api calls: AGENT_PLAYGROUND_KEY (one of the backend's AGENT_API_KEYS) or, without it and only for a backend on this
// machine, the key the backend generated in its data directory. Read at each request, so `npm run dev` can start
// before the backend; never sent to another machine, nor to the browser.
import fs from 'fs';
import path from 'path';

type Env = Record<string, string | undefined>;

const LOCAL_HOSTS = new Set(['localhost', '127.0.0.1', '::1', '[::1]', '0.0.0.0']);

/** Whether the backend runs on this machine, where its key file can be read. */
export function isLocalBackend(backendUrl: string): boolean {
  try {
    return LOCAL_HOSTS.has(new URL(backendUrl).hostname);
  } catch {
    return false;
  }
}

/**
 * Key file of a backend started in `backend/`: AGENT_PLAYGROUND_KEY_FILE, else playground.key in AGENT_DATA_DIR
 * (default ./data); relative paths are the backend's, so they start at `backend/`.
 */
export function playgroundKeyFile(env: Env, repoRoot: string): string {
  const backendDir = path.resolve(repoRoot, 'backend');
  if (env.AGENT_PLAYGROUND_KEY_FILE) return path.resolve(backendDir, env.AGENT_PLAYGROUND_KEY_FILE);
  return path.resolve(backendDir, env.AGENT_DATA_DIR || './data', 'playground.key');
}

/** The key to send now, or null when there is none (the backend then answers 401). */
export function playgroundKey(
  env: Env,
  repoRoot: string,
  read: (file: string) => string = (file) => fs.readFileSync(file, 'utf8'),
): string | null {
  if (env.AGENT_PLAYGROUND_KEY) return env.AGENT_PLAYGROUND_KEY;
  if (!isLocalBackend(env.BACKEND_URL || 'http://localhost:8947')) return null;
  try {
    return read(playgroundKeyFile(env, repoRoot)).trim() || null;
  } catch {
    return null;
  }
}
