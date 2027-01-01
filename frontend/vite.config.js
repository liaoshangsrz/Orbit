import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  plugins: [vue()],
  base: './',
  build: {
    outDir: '../backend/src/main/resources/static',
    emptyOutDir: true,
    assetsInlineLimit: 0
  },
  server: {
    proxy: {
      '/api': 'http://127.0.0.1:8101'
    }
  }
})