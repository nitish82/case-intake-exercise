/**
 * True in the online demo build (`npm run build:demo`, which builds in Vite's "demo" mode). The demo is served as
 * static files with no backend and no model key, so it shows the submitted results but cannot save reviews or add
 * documents. The mode is used instead of an environment file so the setting is part of the repository.
 */
export const READ_ONLY = import.meta.env.MODE === 'demo';
