import { fileURLToPath } from 'node:url';
import { readFileSync } from 'node:fs';
import { defineConfig, loadEnv } from 'vite';

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), 'REPAIR_');
  const target = env.REPAIR_API_TARGET || 'http://localhost:8080';
  const certPath = env.REPAIR_HTTPS_CERT;
  const keyPath = env.REPAIR_HTTPS_KEY;
  if (Boolean(certPath) !== Boolean(keyPath)) {
    throw new Error('请同时设置 REPAIR_HTTPS_CERT 和 REPAIR_HTTPS_KEY');
  }
  const https = certPath ? { cert: readFileSync(certPath), key: readFileSync(keyPath) } : undefined;
  const proxy = {
    '/api': { target, changeOrigin: true },
    '/ws': { target, changeOrigin: true, ws: true, rewriteWsOrigin: true }
  };
  return {
    base: './',
    appType: 'mpa',
    server: { proxy, https },
    preview: { proxy, https },
    build: {
      rollupOptions: {
        input: ['index.html', 'admin/index.html', 'report/index.html'].map(page => fileURLToPath(new URL(page, import.meta.url)))
      }
    }
  };
});
