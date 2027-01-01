import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { orbitDemo } from './demo-api.js'

export default defineConfig(({mode}) => ({
  plugins: [vue(), ...(mode === 'demo' ? [orbitDemo()] : [])],
  base: './',
  build: {
    outDir: '../backend/src/main/resources/static',
    emptyOutDir: true,
    assetsInlineLimit: 0
  },
  server: {
    proxy: mode === 'demo' ? undefined : {
      '/api': process.env.ORBIT_API_TARGET || 'http://127.0.0.1:8100'
    }
  }
}))
