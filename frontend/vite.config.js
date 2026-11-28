import react from '@vitejs/plugin-react'
import { defineConfig, loadEnv } from 'vite'

// https://vite.dev/config/
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, '.', '')
  return {
    plugins: [react()],
    server: {
      proxy: Object.fromEntries(
        ['/auth', '/employees', '/departments', '/dashboard', '/api', '/notifications', '/performance', '/history', '/reports', '/leave-grants', '/holidays'].map((path) => [
          path,
          { target: env.VITE_API_TARGET || 'http://localhost:8001', changeOrigin: true },
        ]),
      ),
    },
  }
})
