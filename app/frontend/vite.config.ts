import { fileURLToPath, URL } from 'node:url'

import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'
import vueDevTools from 'vite-plugin-vue-devtools'

// The dev server only answers the hosts listed here. Besides the nginx upstream
// name, allow the public host from VITE_APP_BASE_URL (e.g. a dev server behind TLS).
function allowedHosts(mode: string): string[] {
  const hosts = ['frontend-dev']
  const baseUrl = loadEnv(mode, '.', 'VITE_').VITE_APP_BASE_URL
  try {
    if (baseUrl) hosts.push(new URL(baseUrl).hostname)
  } catch {
    // not a full URL: leave the list as it is
  }
  return hosts
}

export default defineConfig(({ mode }) => ({
  envDir: '.',
  plugins: [
    vue(),
    vueDevTools(),
  ],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    allowedHosts: allowedHosts(mode),
  },
}))
