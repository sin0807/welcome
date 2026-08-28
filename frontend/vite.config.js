import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  plugins: [vue()],
  build: {
    rollupOptions: {
      output: {
        // 把体积大的三方库拆成独立 vendor chunk，首屏加载更快（演示时弱网也不卡）
        manualChunks: {
          vue: ['vue', 'vue-router', 'pinia'],
          element: ['element-plus', '@element-plus/icons-vue'],
          axios: ['axios']
        }
      }
    }
  },
  server: {
    port: 5173,
    // 本地开发：/api 请求由 Vite 转发到后端 8080，全程同源，联调阶段不会遇到跨域问题
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true
      }
    }
  }
})
