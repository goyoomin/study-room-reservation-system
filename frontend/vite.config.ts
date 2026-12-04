import react from '@vitejs/plugin-react'
import { defineConfig, loadEnv } from 'vite'

export default defineConfig(({ mode, command, isPreview }) => {
  const env = loadEnv(mode, process.cwd(), '')
  const apiTarget = env.DEV_API_PROXY_TARGET
  const allowedHost = env.DEV_ALLOWED_HOST
  const jupyterPrefix = command === 'serve' && !isPreview ? process.env.JUPYTERHUB_SERVICE_PREFIX : undefined
  const port = 5173
  const base = jupyterPrefix ? `${jupyterPrefix}proxy/absolute/${port}/` : '/'
  const apiPrefix = `${base}api`

  return {
    base,
    plugins: [react()],
    server: {
      host: '127.0.0.1',
      port,
      strictPort: true,
      allowedHosts: allowedHost ? [allowedHost] : undefined,
      proxy: apiTarget
        ? {
            [apiPrefix]: {
              target: apiTarget,
              changeOrigin: true,
              rewrite: (path) => (base === '/' ? path : path.replace(base, '/')),
            },
          }
        : undefined,
    },
  }
})
