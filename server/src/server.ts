import { existsSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import cookie from '@fastify/cookie';
import rateLimit from '@fastify/rate-limit';
import serveStatic from '@fastify/static';
import Fastify, { type FastifyInstance, type FastifyRequest } from 'fastify';
import type { CodeService } from './codes.ts';
import type { Config } from './config.ts';
import type { Db } from './db.ts';
import { ApiError } from './errors.ts';
import { adminRoutes } from './routes/admin.ts';
import { appRoutes } from './routes/app.ts';

const DASHBOARD = fileURLToPath(new URL('../admin/dist/', import.meta.url));
const SITE = fileURLToPath(new URL('../site/dist/', import.meta.url));
const DOWNLOADS = fileURLToPath(new URL('../downloads/', import.meta.url));

export async function buildServer({ db, config, codes, logger = false }: { db: Db; config: Config; codes: CodeService | null; logger?: boolean }): Promise<FastifyInstance> {
  const app = Fastify({
    trustProxy: (_address: string, hop: number) => hop < config.trustProxy,
    // URLs can hold phone numbers, so only the route pattern is logged.
    logger: logger ? { serializers: { req: (r: FastifyRequest) => ({ method: r.method, route: r.routeOptions?.url }) } } : false,
  });

  app.setErrorHandler((error: Error & { statusCode?: number; code?: string }, request, reply) => {
    if (error instanceof ApiError) return reply.code(error.statusCode).send({ code: error.code, message: error.message });
    const status = error.statusCode ?? 500;
    if (status === 429) return reply.code(429).send({ code: 'too_many', message: 'محاولات كتير. جرّب تاني بعد شوية.' });
    if (status < 500) return reply.code(status).send({ code: 'bad_request', message: 'البيانات المبعوتة مش مظبوطة.' });
    request.log.error(error);
    return reply.code(500).send({ code: 'server_error', message: 'حصلت مشكلة عندنا. جرّب تاني.' });
  });

  app.addHook('onSend', async (request, reply) => {
    reply.header('X-Content-Type-Options', 'nosniff');
    reply.header('Referrer-Policy', 'no-referrer');
    reply.header('Content-Security-Policy', "default-src 'self'; img-src 'self' data:; font-src 'self' data:; frame-ancestors 'none'; base-uri 'none'; form-action 'self'");
    if (config.production) reply.header('Strict-Transport-Security', 'max-age=31536000');
    if (/^\/(v1|admin\/api)\//.test(request.url)) reply.header('Cache-Control', 'no-store');
  });

  await app.register(cookie);
  if (config.rateLimits) await app.register(rateLimit, { max: 300, timeWindow: '1 minute' });

  app.get('/health', async () => {
    await db.query('SELECT 1');
    return { ok: true };
  });
  await app.register(appRoutes, { prefix: '/v1', db, config, codes });
  await app.register(adminRoutes, { prefix: '/admin/api', db, config });
  if (existsSync(DASHBOARD)) {
    await app.register(serveStatic, { root: DASHBOARD, prefix: '/admin/' });
    app.get('/admin', (_request, reply) => reply.redirect('/admin/'));
  }
  // The Android app files, put there by hand and not part of the image.
  if (existsSync(DOWNLOADS)) await app.register(serveStatic, { root: DOWNLOADS, prefix: '/download/', index: false, decorateReply: false });
  // The public pages, at /, /privacy and /remove.
  if (existsSync(SITE)) await app.register(serveStatic, { root: SITE, extensions: ['html'], decorateReply: false });
  return app;
}
