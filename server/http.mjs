import { createServer } from 'node:http';
import { readFile } from 'node:fs/promises';
import { pathToFileURL } from 'node:url';
import api from './routes/api.mjs';
import push from './routes/push.mjs';

const pages = new Set(['index.html','verify.html','verify.js','privacy.html','safety.html','delete-account.html']);
export function createApp() {
  return createServer(async (req, res) => {
    try {
      const path = req.url.split('?')[0];
      if (path.startsWith('/api/')) {
        const init = { method: req.method, headers: req.headers };
        if (req.method === 'POST') Object.assign(init, { body: req, duplex: 'half' });
        else if (req.method !== 'GET' && req.method !== 'HEAD') {
          res.writeHead(405).end();
          return;
        }
        const handler = path === '/api/sendPush' ? push : api;
        const response = await handler(new Request('http://localhost' + path, init));
        res.writeHead(response.status, Object.fromEntries(response.headers));
        res.end(Buffer.from(await response.arrayBuffer()));
        return;
      }
      const name = path === '/' ? 'index.html' : path.slice(1);
      if (!path.startsWith('/') || !pages.has(name)) return res.writeHead(404).end();
      if (!['HEAD','GET'].includes(req.method)) return res.writeHead(405).end();
      const body = await readFile(new URL('./public/' + name, import.meta.url));
      res.writeHead(200, {
        'content-type': (name.endsWith('.js') ? 'text/javascript' : 'text/html') + '; charset=utf-8',
        'x-content-type-options': 'nosniff', 'referrer-policy': 'no-referrer'
      });
      res.end(body);
    } catch {
      if (!res.headersSent) res.writeHead(500);
      res.end();
    }
  });
}
if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  createApp().listen(Number(process.env.PORT || 8080));
}
