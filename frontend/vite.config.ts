import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

const proxy = { '/api': process.env.API_PROXY_TARGET ?? 'http://localhost:8080' }

export default defineConfig({
  plugins: [react()],
  server: { proxy },
  preview: { proxy },
})
