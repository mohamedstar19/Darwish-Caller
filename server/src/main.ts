import { loadConfig } from './config.ts';
import { createPool, migrate } from './db.ts';
import { buildServer } from './server.ts';
import { createSms } from './sms.ts';

const config = loadConfig();
const sms = createSms(config.smsProvider);
const db = createPool(config.databaseUrl);
await migrate(db);
const app = await buildServer({ db, config, sms, logger: true });
await app.listen({ port: config.port, host: config.host });

for (const signal of ['SIGINT', 'SIGTERM'] as const) {
  process.once(signal, async () => {
    await app.close();
    await db.end();
  });
}
