/**
 * Set for the online demo build (`npm run build:demo`, see .env.demo). The demo is served as static files with no
 * backend and no model key, so it shows the submitted results but cannot save reviews or add documents.
 */
export const READ_ONLY = import.meta.env.VITE_READ_ONLY === 'true';
