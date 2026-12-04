import { defineConfig, mergeConfig } from 'vitest/config';
import viteConfig from './vite.config';

// Pruebas del frontend (DAS, sección 6.1): jsdom y cobertura en lcov para SonarCloud.
export default mergeConfig(
  viteConfig,
  defineConfig({
    test: {
      environment: 'jsdom',
      setupFiles: ['./src/test/setup.ts'],
      restoreMocks: true,
      coverage: {
        provider: 'v8',
        reporter: ['text-summary', 'lcov'],
        reportsDirectory: 'coverage',
        include: ['src/**/*.{ts,tsx}'],
      },
    },
  }),
);
