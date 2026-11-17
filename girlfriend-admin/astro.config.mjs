import { defineConfig } from 'astro/config';
import vue from '@astrojs/vue';

// 部署在 https://services.fanhua.moe/gf/admin/
export default defineConfig({
  base: '/gf/admin',
  outDir: './dist',
  integrations: [vue()],
  server: { port: 4321 },
  vite: {
    server: {
      proxy: {
        '/gf/api': {
          target: 'http://127.0.0.1:60001',
          changeOrigin: true,
        },
      },
    },
  },
});
