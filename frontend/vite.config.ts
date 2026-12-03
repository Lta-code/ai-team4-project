import { resolve } from 'node:path';
import { loadEnv, type Plugin } from 'vite';
import { defineConfig } from 'vitest/config';
import react from '@vitejs/plugin-react';

function dualWebRouteRewritePlugin(): Plugin {
  const handleReq = (
    req: { url?: string },
    res: {
      statusCode: number;
      setHeader: (name: string, value: string) => void;
      end: () => void;
    },
    next: () => void
  ): void => {
    if (!req.url) {
      next();
      return;
    }
    const [pathname, query] = req.url.split('?');
    if (pathname === '/') {
      res.statusCode = 302;
      res.setHeader('Location', query ? `/client4?${query}` : '/client4');
      res.end();
      return;
    }
    if (pathname === '/client4' || pathname === '/client4/' || pathname === '/login' || pathname === '/register') {
      req.url = query ? `/client4.html?${query}` : '/client4.html';
    } else if (['/admin4', '/admin4/', '/staff4', '/staff4/'].includes(pathname)) {
      req.url = query ? `/admin4.html?${query}` : '/admin4.html';
    }
    next();
  };

  return {
    name: 'dual-web-route-rewrite',
    configureServer(server) {
      server.middlewares.use(handleReq);
    },
    configurePreviewServer(server) {
      server.middlewares.use(handleReq);
    }
  };
}

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, '.', '');
  const proxyTarget = env.VITE_PROXY_TARGET || 'http://127.0.0.1:8080';

  return {
    plugins: [react(), dualWebRouteRewritePlugin()],
    build: {
      rollupOptions: {
        input: {
          index: resolve(__dirname, 'index.html'),
          client4: resolve(__dirname, 'client4.html'),
          admin4: resolve(__dirname, 'admin4.html')
        }
      }
    },
    server: {
      port: 5173,
      host: '127.0.0.1',
      proxy: {
        '/api': {
          target: proxyTarget,
          changeOrigin: true
        },
        '/ws': {
          target: proxyTarget,
          changeOrigin: true,
          ws: true
        }
      }
    },
    test: {
      environment: 'jsdom',
      setupFiles: './src/test/setup.ts'
    }
  };
});
