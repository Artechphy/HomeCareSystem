import path from 'node:path';
import { fileURLToPath } from 'node:url';
import react from '@vitejs/plugin-react';
import { defineConfig } from 'vite';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const shellNodeModules = path.resolve(__dirname, 'node_modules');

export default defineConfig({
  plugins: [react()],
  resolve: {
    dedupe: ['react', 'react-dom'],
    alias: {
      '@shell': path.resolve(__dirname, 'src'),
      '@modules': path.resolve(__dirname, '../modules'),
      react: path.resolve(shellNodeModules, 'react'),
      'react-dom': path.resolve(shellNodeModules, 'react-dom'),
      'lucide-react': path.resolve(shellNodeModules, 'lucide-react'),
    },
  },
  server: {
    host: '127.0.0.1',
    port: 5173,
    proxy: {
      '/api': {
        target: 'http://127.0.0.1:8080',
        changeOrigin: false,
      },
    },
    fs: {
      allow: [path.resolve(__dirname, '..')],
    },
  },
});
