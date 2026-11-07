import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

const apiTarget = process.env.VITE_API_PROXY_TARGET || 'http://localhost:8080';

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    strictPort: true,
    host: '0.0.0.0',
    allowedHosts: ['.localhost'],
    proxy: {
      '/api': { target: apiTarget, changeOrigin: false },
      '/c': {
        target: apiTarget,
        changeOrigin: false,
        bypass(request) {
          if (/^\/c\/[a-z0-9-]+\/api(?:\/|$)/i.test(request.url || '')) return undefined;
          if (request.headers.accept?.includes('text/html')) return '/index.html';
          return undefined;
        },
      },
    },
  },
});
