import { defineConfig } from 'vitest/config'
import vue from '@vitejs/plugin-vue'
import tailwindcss from '@tailwindcss/vite'

// The backend (Spring Boot) answers /api, the Discord login (/oauth2, /login/oauth2) and the logout.
// In dev, Vite forwards these paths to it: the browser only talks to the Vite origin, so the session
// cookie and the CSRF cookie work without CORS. The Host header is kept (changeOrigin: false, which the
// short `'/api': url` form does not do), so the backend builds the Discord redirect URI on the Vite
// origin: http://localhost:5173/login/oauth2/code/discord.
const target = process.env.LGW_BACKEND_URL ?? 'http://localhost:8080'
const backend = { target, changeOrigin: false, xfwd: true }

export default defineConfig({
  plugins: [vue(), tailwindcss()],
  server: {
    port: 5173,
    strictPort: true,
    proxy: {
      '/api': backend,
      '/oauth2': backend,
      '/login/oauth2': backend,
    },
  },
  test: {
    environment: 'jsdom',
    include: ['src/**/*.spec.ts'],
  },
})
