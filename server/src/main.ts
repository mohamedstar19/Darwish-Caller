import { createCodes } from './codes.ts';
import { loadConfig } from './config.ts';
import { createPool, migrate } from './db.ts';
import { buildServer } from './server.ts';

const config = loadConfig();
const db = createPool(config.databaseUrl);
await migrate(db);
const app = await buildServer({ db, config, codes: createCodes(config), logger: true });
await app.listen({ port: config.port, host: config.host });

for (const signal of ['SIGINT', 'SIGTERM'] as const) {
  process.once(signal, async () => {
    await app.close();
    await db.end();
  });
}
