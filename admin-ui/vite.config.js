import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import { fileURLToPath } from 'node:url'

// `npm run dev`   -> http://localhost:5173 with API calls proxied to the running services.
// `npm run build` -> writes the app into api-management-service, which serves it on :8081.
export default defineConfig({
  plugins: [react()],
  build: {
    outDir: fileURLToPath(new URL('../api-management-service/src/main/resources/static', import.meta.url)),
    emptyOutDir: true,
  },
  server: {
    port: 5173,
    proxy: {
      '/api': 'http://localhost:8081',
      '/analytics-api': {
        target: 'http://localhost:8082',
        changeOrigin: true,
        rewrite: (path) => path.replace(/^\/analytics-api/, ''),
      },
    },
  },
})
