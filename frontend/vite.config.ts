import { defineConfig, loadEnv } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

export default defineConfig(({ mode }) => {
  const { API_TARGET } = loadEnv(mode, process.cwd(), 'API_')
  const proxy = { '/api': API_TARGET || 'http://127.0.0.1:8080' }
  return {
    cacheDir: '.vite',
    plugins: [react(), tailwindcss()],
    server: { proxy },
    preview: { proxy },
  }
})
