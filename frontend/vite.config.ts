/// <reference types="vitest/config" />
import path from 'path';
import { defineConfig, loadEnv } from 'vite';
import react from '@vitejs/plugin-react';
import tailwindcss from '@tailwindcss/vite';
import { playgroundKey } from './proxy/playgroundKey';
import pkg from './package.json';

// The browser only talks to /api on this origin. The dev server proxies it to the backend and adds the
// playground key there, so the key never reaches the browser. BACKEND_URL and AGENT_PLAYGROUND_KEY come from the
// environment or the monorepo's root .env; they are not VITE_* variables, so Vite never exposes them.
// Without AGENT_PLAYGROUND_KEY, a local backend's generated key is read at each request (see proxy/playgroundKey.ts).
export default defineConfig(({ mode }) => {
  const env = { ...loadEnv(mode, path.resolve(__dirname, '..'), ''), ...process.env };
  const backendUrl = env.BACKEND_URL || 'http://localhost:8947';
  if (env.AGENT_API_KEY) {
    console.warn('AGENT_API_KEY is no longer read and was ignored: the playground key is now AGENT_PLAYGROUND_KEY');
  }
  const repoRoot = path.resolve(__dirname, '..');

  return {
    server: {
      port: 3947,
      // Vite's default host, localhost: the playground has no password in development, so other machines on the
      // network must not reach it. To test from a phone, run `npm run dev -- --host` on a network you trust.
      proxy: {
        // Web chat of the web channels (widget and visitors' API): no key, as for any site that embeds it
        '/public/': { target: backendUrl, changeOrigin: true, xfwd: true },
        // http-proxy pipes the response as it comes, so streamed answers (text/event-stream) are not held
        '/api': {
          target: backendUrl,
          changeOrigin: true,
          rewrite: (p) => p.replace(/^\/api/, ''),
          configure: (proxy) => {
            proxy.on('proxyReq', (proxyReq) => {
              const key = playgroundKey(env, repoRoot);
              if (key) proxyReq.setHeader('Authorization', `Bearer ${key}`);
              // The screen's own calls stay out of the calls of the API runs (as the nginx proxy does)
              proxyReq.setHeader('X-Agent-Client', 'playground');
            });
            // Backend down: a 502 that says which address failed, instead of an empty 500
            proxy.on('error', (err, _req, res) => {
              if (!('writeHead' in res) || res.headersSent) return;
              const message = `The playground could not reach the backend at ${backendUrl} (${(err as any).code ?? err.message}). Check that it is running.`;
              res.writeHead(502, { 'Content-Type': 'application/json' });
              res.end(JSON.stringify({ error: { message, code: 'backend_unreachable' } }));
            });
          },
        },
      },
    },
    // The version and the build time, shown in the menu: a container still on an old build is easy to spot
    define: {
      __APP_VERSION__: JSON.stringify(pkg.version),
      __APP_BUILT_AT__: JSON.stringify(new Date().toISOString()),
    },
    plugins: [react(), tailwindcss()],
    resolve: {
      alias: {
        '@': path.resolve(__dirname, '.'),
      },
    },
    test: {
      environment: 'node',
    },
  };
});
