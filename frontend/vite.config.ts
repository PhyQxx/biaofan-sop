import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'

export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    port: 8011,
    proxy: {
      '/api': {
        target: 'http://localhost:8013',
        changeOrigin: true,
      },
      // 上传的图片由后端作为静态资源提供
      '/uploads': {
        target: 'http://localhost:8013',
        changeOrigin: true,
      },
    },
  },
  build: {
    minify: 'esbuild',
    sourcemap: false,
    chunkSizeWarningLimit: 1000,
    rollupOptions: {
      output: {
        manualChunks(id) {
          if (id.includes('element-plus')) return 'element-plus'
          if (id.includes('node_modules')) {
            if (/vue|vue-router|pinia/.test(id)) return 'vue-vendor'
          }
        },
      },
    },
  },
})
