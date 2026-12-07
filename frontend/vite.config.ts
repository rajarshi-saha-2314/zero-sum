import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// In dev, /api goes to the gateway on localhost:8080; on Vercel a rewrite does the same job.
export default defineConfig({
  plugins: [react()],
  server: {
    proxy: {
      '/api': { target: 'http://localhost:8080', changeOrigin: true },
    },
  },
})
