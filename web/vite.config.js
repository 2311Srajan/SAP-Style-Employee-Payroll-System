import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// The sample data lives with the Java code, so both sides read the same files.
export default defineConfig({ base: './', plugins: [react()], server: { fs: { allow: ['..'] } } });
