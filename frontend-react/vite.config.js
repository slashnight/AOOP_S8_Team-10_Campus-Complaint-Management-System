import { defineConfig, loadEnv } from 'vite'
import react from '@vitejs/plugin-react'
import path from 'path'

export default defineConfig(({ mode }) => {
  const rootDir = path.resolve(__dirname, '..')
  const env = loadEnv(mode, rootDir, '')
  const backendUrl = env.VITE_BACKEND_URL || 'http://localhost:8080'
  const vitePort = Number(env.VITE_PORT) || 5173

  return {
    plugins: [react()],
    envDir: '..',
    publicDir: '../Frontend',
    server: {
      port: vitePort,
      proxy: {
        '/api': {
          target: backendUrl,
          changeOrigin: true
        },
        '/uploads': {
          target: backendUrl,
          changeOrigin: true
        }
      }
    }
  }
})
