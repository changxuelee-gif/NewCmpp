import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'

// CMPP 前端构建配置 (licx 2026-12)
// 开发态 /api 与 /upload 代理到本地 8080 后端; 生产由 Nginx 同源代理。
export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url))
    }
  },
  server: {
    host: '0.0.0.0',
    port: 5173,
    proxy: {
      '/api': { target: 'http://127.0.0.1:8080', changeOrigin: true },
      '/upload': { target: 'http://127.0.0.1:8080', changeOrigin: true },
      // 阶段8 前台动态页面匿名渲染入口, 开发态代理到后端 8080
      // 注意: 必须带尾斜杠 '/p/' 做精确前缀匹配; 若写 '/p' 会因 startsWith 误匹配前端 SPA 路由 '/publish/*'
      '/p/': { target: 'http://127.0.0.1:8080', changeOrigin: true },
      '/portal/': { target: 'http://127.0.0.1:8080', changeOrigin: true }
    }
  },
  build: {
    outDir: 'dist',
    sourcemap: false,
    chunkSizeWarningLimit: 1600,
    rollupOptions: {
      output: {
        manualChunks: {
          vue: ['vue', 'vue-router', 'pinia'],
          element: ['element-plus', '@element-plus/icons-vue']
        }
      }
    }
  }
})
