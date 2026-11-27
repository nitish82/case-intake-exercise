// Serves the demo build (frontend/dist) the way Vercel will: static files plus the rewrites in ../vercel.json.
// For checking the online demo locally before deploying:  npm run build:demo && npm run serve:demo
import { createServer } from 'node:http';
import { existsSync, readFileSync, statSync } from 'node:fs';
import { dirname, extname, join, normalize } from 'node:path';
import { fileURLToPath } from 'node:url';

const repo = join(dirname(fileURLToPath(import.meta.url)), '..', '..');
const dist = join(repo, 'frontend', 'dist');
const port = Number(process.env.PORT ?? 4173);
const rewrites = JSON.parse(readFileSync(join(repo, 'vercel.json'), 'utf8')).rewrites;
const TYPES = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.json': 'application/json', '.pdf': 'application/pdf', '.svg': 'image/svg+xml' };

/** First matching rewrite, Vercel style: ":name" matches one path segment. */
function rewrite(path) {
  for (const { source, destination } of rewrites) {
    const names = [];
    const pattern = new RegExp('^' + source.replace(/:([a-zA-Z]+)/g, (_, n) => (names.push(n), '([^/]+)')) + '$');
    const match = path.match(pattern);
    if (match) return names.reduce((d, n, i) => d.replace(`:${n}`, match[i + 1]), destination);
  }
  return path;
}

createServer((request, response) => {
  const path = rewrite(decodeURIComponent(new URL(request.url, 'http://x').pathname));
  let file = normalize(join(dist, path === '/' ? 'index.html' : path));
  if (!file.startsWith(dist) || !existsSync(file) || statSync(file).isDirectory()) {
    response.writeHead(404).end('Not found');
    return;
  }
  response.writeHead(200, { 'Content-Type': TYPES[extname(file)] ?? 'application/octet-stream' }).end(readFileSync(file));
}).listen(port, () => console.log(`Demo on http://localhost:${port}`));
