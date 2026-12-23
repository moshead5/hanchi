import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// 개발 서버가 API 요청을 백엔드로 넘긴다. 같은 주소로 요청하므로 CORS 설정이 필요 없다.
const backend = process.env.BACKEND_URL ?? 'http://localhost:8080'
const proxy = { '/api': backend, '/v3': backend }

export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: { proxy },
  preview: { proxy },
})
