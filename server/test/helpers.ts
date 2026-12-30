import { randomBytes } from 'node:crypto';
import { after } from 'node:test';
import type { FastifyInstance, InjectOptions } from 'fastify';
import type { CodeService } from '../src/codes.ts';
import type { Config } from '../src/config.ts';
import { hashPassword } from '../src/crypto.ts';
import { createPool, migrate, type Db } from '../src/db.ts';
import { buildServer } from '../src/server.ts';

const BASE = process.env.TEST_DATABASE_URL ?? 'postgres://meen:meen@127.0.0.1:5432/postgres';

export interface World { app: FastifyInstance; db: Db; config: Config; call: Call; signUp: (phone: string, name?: string) => Promise<string>; adminCookie: () => Promise<string> }
type Call = (method: InjectOptions['method'], url: string, options?: { token?: string; cookie?: string; body?: object }) => Promise<{ status: number; body: any; cookie: string }>;

/** A server on its own fresh database, removed when the test file ends. */
export async function world(overrides: Partial<Config> = {}, codes: CodeService | null = null): Promise<World> {
  const name = `meen_test_${randomBytes(6).toString('hex')}`;
  const root = createPool(BASE);
  await root.query(`CREATE DATABASE ${name}`);
  const url = new URL(BASE);
  url.pathname = `/${name}`;
  const db = createPool(url.href);
  await migrate(db);
  const config: Config = {
    production: false, port: 0, host: '127.0.0.1', databaseUrl: url.href, phonePepper: 'p'.repeat(40), namesKey: Buffer.alloc(32, 7),
    otpProvider: 'test', otpUrl: '', otpApiKey: '', trustProxy: 0, rateLimits: false, ...overrides,
  };
  const app = await buildServer({ db, config, codes });
  after(async () => {
    await app.close();
    await db.end();
    await root.query(`DROP DATABASE ${name} WITH (FORCE)`);
    await root.end();
  });

  const call: Call = async (method, url, { token, cookie, body } = {}) => {
    const res = await app.inject({
      method, url, ...(body && { payload: body }),
      headers: { ...(token && { authorization: `Bearer ${token}` }), ...(cookie && { cookie }) },
    });
    return { status: res.statusCode, body: res.body ? JSON.parse(res.body) : null, cookie: String(res.headers['set-cookie'] ?? '').split(';')[0]! };
  };
  const signUp = async (phone: string, displayName?: string) => {
    const { body } = await call('POST', '/v1/auth/start', { body: { phone } });
    const verified = await call('POST', '/v1/auth/verify', { body: { phone, code: body.devCode } });
    if (displayName) await call('PATCH', '/v1/me', { token: verified.body.token, body: { displayName } });
    return verified.body.token as string;
  };
  const adminCookie = async () => {
    await db.query('INSERT INTO admins (email, password_hash) VALUES ($1, $2)', ['admin@example.com', await hashPassword('correct horse battery')]);
    return (await call('POST', '/admin/api/login', { body: { email: 'Admin@example.com', password: 'correct horse battery' } })).cookie;
  };
  return { app, db, config, call, signUp, adminCookie };
}
