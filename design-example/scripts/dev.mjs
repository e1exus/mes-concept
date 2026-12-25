import { build, createServer, preview } from 'vite';

const server = { host: '127.0.0.1', port: 4173 };

// Vite rejects file requests under POSIX paths that contain a colon.
if (process.platform === 'win32' || !process.cwd().includes(':')) {
  const app = await createServer({ server });
  await app.listen();
  app.printUrls();
} else {
  const watcher = await build({ build: { watch: {} } });
  await new Promise((resolve, reject) => {
    watcher.on('event', event => {
      if (event.code === 'END') resolve();
      if (event.code === 'ERROR') reject(event.error);
    });
  });
  const app = await preview({ preview: server });
  app.printUrls();
}
