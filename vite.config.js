import { defineConfig, loadEnv } from 'vite';

export default defineConfig(({ mode }) => {
  const { FINCORE_BACKEND_URL } = loadEnv(mode, process.cwd(), 'FINCORE_');
  const proxy = {
    '/api': {
      target: FINCORE_BACKEND_URL || 'http://127.0.0.1:8080',
    },
  };

  return { server: { proxy }, preview: { proxy } };
});
