import { defineConfig, loadEnv } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

export default defineConfig(({ mode }) => {
  const { API_TARGET } = loadEnv(mode, process.cwd(), 'API_')
  const proxy = { '/api': API_TARGET || 'http://127.0.0.1:8080' }
  return {
    cacheDir: '.vite',
    plugins: [react(), tailwindcss()],
    build: {
      rollupOptions: {
        output: {
          manualChunks(id) {
            const normalized = id.replace(/\\/g, '/')
            if (normalized.includes('node_modules')) {
              if (normalized.includes('lucide-react')) return 'vendor-icons'
              if (normalized.includes('axios')) return 'vendor-http'
              if (normalized.includes('react-router') || normalized.includes('@remix-run')) return 'vendor-router'
              if (normalized.includes('@tanstack')) return 'vendor-query'
              if (normalized.includes('react-hook-form')) return 'vendor-forms'
              return 'vendor-react'
            }
            if (normalized.includes('/src/features/ai-chat/')) return 'feature-ai-chat'
            return undefined
          },
        },
      },
    },
    server: {
      proxy,
      watch: process.env.VITE_USE_POLLING === 'true'
        ? { usePolling: true, interval: 500 }
        : undefined,
    },
    preview: { proxy },
  }
})
