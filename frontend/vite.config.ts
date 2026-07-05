import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

const backendTarget = process.env.VITE_BACKEND_TARGET || 'http://localhost:8080';

export default defineConfig({
  plugins: [react()],
  css: {
    modules: {
      generateScopedName: '[local]'
    }
  },
  server: {
    port: 5173,
    proxy: {
      '/api': backendTarget,
      '/actuator': backendTarget
    }
  }
});
