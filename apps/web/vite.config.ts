import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'
export default defineConfig({
 plugins: [react(), tailwindcss()],
 server: {
  host: '0.0.0.0',
  allowedHosts: ['.e2b.app'],
  proxy: { '/api': { target: process.env.API_PROXY_TARGET || 'http://127.0.0.1:8080', changeOrigin: true } },
 },
 preview: { host: '0.0.0.0', allowedHosts: ['.e2b.app'] },
})
