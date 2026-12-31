import type { FastifyInstance, FastifyRequest } from 'fastify';
import type { Config } from '../config.ts';
import { hashPassword, hashToken, newToken, verifyPassword } from '../crypto.ts';
import { transaction, type Db, type Tx } from '../db.ts';
import { ApiError } from '../errors.ts';
import { maskPhone } from '../phone.ts';

declare module 'fastify' {
  interface FastifyRequest { admin: { id: string; email: string } }
}

const COOKIE = 'meen_admin';
const PAGE = 50;
/** Days on the dashboard follow the Egyptian calendar, wherever the server runs. */
const DAY = (column: string) => `(${column} AT TIME ZONE 'Africa/Cairo')::date`;
const TODAY = DAY('now()');

const page = { type: 'integer', minimum: 1, maximum: 100_000, default: 1 };

export async function adminRoutes(app: FastifyInstance, { db, config }: { db: Db; config: Config }) {
  const cookie = { path: '/admin/api', httpOnly: true, secure: config.production, sameSite: 'strict' as const, maxAge: 12 * 3600 };
  // Compared against when the email is unknown, so both cases take the same time.
  const decoy = await hashPassword(newToken());

  const audit = (tx: Tx, adminId: string, action: string, target: string, detail: object) =>
    tx.query('INSERT INTO audit_log (admin_id, action, target, detail) VALUES ($1, $2, $3, $4)', [adminId, action, target, detail]);

  app.post<{ Body: { email: string; password: string } }>(
    '/login',
    {
      config: { rateLimit: { max: 10, timeWindow: '15 minutes' } },
      schema: { body: { type: 'object', required: ['email', 'password'], properties: { email: { type: 'string', maxLength: 200 }, password: { type: 'string', maxLength: 200 } } } },
    },
    async (request, reply) => {
      const { rows } = await db.query<{ id: string; email: string; password_hash: string }>('SELECT * FROM admins WHERE email = $1', [request.body.email.trim().toLowerCase()]);
      const admin = rows[0];
      const valid = await verifyPassword(request.body.password, admin?.password_hash ?? decoy);
      if (!admin || !valid) throw new ApiError(401, 'login_wrong', 'الإيميل أو كلمة السر غلط.');
      const token = newToken();
      await db.query('DELETE FROM admin_sessions WHERE expires_at < now()');
      await db.query(`INSERT INTO admin_sessions (token_hash, admin_id, expires_at) VALUES ($1, $2, now() + interval '12 hours')`, [hashToken(token), admin.id]);
      reply.setCookie(COOKIE, token, cookie);
      return { email: admin.email };
    },
  );

  await app.register(async (secure) => {
    secure.decorateRequest('admin', null as unknown as { id: string; email: string });
    secure.addHook('onRequest', async (request: FastifyRequest) => {
      const token = request.cookies[COOKIE];
      const { rows } = token
        ? await db.query<{ id: string; email: string }>('SELECT a.id, a.email FROM admin_sessions s JOIN admins a ON a.id = s.admin_id WHERE s.token_hash = $1 AND s.expires_at > now()', [hashToken(token)])
        : { rows: [] };
      if (!rows[0]) throw new ApiError(401, 'login_required', 'سجّل دخولك الأول.');
      request.admin = rows[0];
    });

    secure.get('/me', async (request) => ({ email: request.admin.email }));

    secure.post('/logout', async (request, reply) => {
      await db.query('DELETE FROM admin_sessions WHERE token_hash = $1', [hashToken(request.cookies[COOKIE]!)]);
      return reply.clearCookie(COOKIE, cookie).code(204).send();
    });

    secure.get('/overview', async () => {
      const [totals, days, countries] = await Promise.all([
        db.query(
          `SELECT count(*)::int AS users,
             count(*) FILTER (WHERE ${DAY('created_at')} = ${TODAY})::int AS "newToday",
             count(*) FILTER (WHERE ${DAY('last_seen_at')} = ${TODAY})::int AS "activeToday",
             count(*) FILTER (WHERE plan <> 'free')::int AS subscribers,
             count(*) FILTER (WHERE plan = 'business')::int AS businesses,
             count(*) FILTER (WHERE status = 'suspended')::int AS suspended,
             (SELECT count(*)::int FROM report_cases WHERE status = 'open') AS "openReports",
             (SELECT min(created_at) FROM report_cases WHERE status = 'open') AS "oldestReport"
           FROM users`,
        ),
        db.query(
          `SELECT to_char(d, 'YYYY-MM-DD') AS day, count(u.id)::int AS count
           FROM generate_series(${TODAY} - 13, ${TODAY}, interval '1 day') d
           LEFT JOIN users u ON ${DAY('u.created_at')} = d::date GROUP BY d ORDER BY d`,
        ),
        db.query('SELECT country, count(*)::int AS count FROM users GROUP BY country ORDER BY count DESC, country'),
      ]);
      return { ...totals.rows[0], days: days.rows, countries: countries.rows };
    });

    secure.get<{ Querystring: { q: string; filter: string; page: number } }>(
      '/users',
      { schema: { querystring: { type: 'object', properties: { q: { type: 'string', maxLength: 60, default: '' }, filter: { enum: ['all', 'paid', 'business', 'card', 'suspended'], default: 'all' }, page } } } },
      async (request) => {
        const { filter } = request.query;
        const q = request.query.q.trim();
        const like = q.replace(/[\\%_]/g, '\\$&');
        // Numbers are masked on screen, so a number search has to be specific: at least the last four digits.
        const digits = /^[\d\s+]+$/.test(q) ? q.replace(/\D/g, '').replace(/^0/, '') : '';
        const where = `($1 = '' OR display_name ILIKE '%' || $1 || '%' OR (length($2) >= 4 AND phone LIKE '%' || $2))
          AND ($3 = 'all' OR ($3 = 'suspended' AND status = 'suspended') OR ($3 = 'card' AND k.user_id IS NOT NULL) OR plan = $3)`;
        const from = 'users LEFT JOIN call_cards k ON k.user_id = id';
        const args = [like, digits, filter];
        const [list, total] = await Promise.all([
          db.query(
            `SELECT id, display_name AS name, phone, country, plan, status, created_at AS "createdAt", last_seen_at AS "lastSeenAt",
               CASE WHEN k.user_id IS NOT NULL THEN json_build_object('job', k.job, 'company', k.company, 'photo', k.photo IS NOT NULL, 'version', extract(epoch FROM k.updated_at)) END AS card
             FROM ${from} WHERE ${where} ORDER BY created_at DESC, id LIMIT ${PAGE} OFFSET $4`,
            [...args, (request.query.page - 1) * PAGE],
          ),
          db.query<{ n: number }>(`SELECT count(*)::int AS n FROM ${from} WHERE ${where}`, args),
        ]);
        return { total: total.rows[0]!.n, pageSize: PAGE, users: list.rows.map((u) => ({ ...u, phone: maskPhone(u.phone) })) };
      },
    );

    // Strangers see these when the user calls, so an admin can look at them and take them down.
    const userId = { type: 'object', properties: { id: { type: 'string', format: 'uuid' } } };
    secure.get<{ Params: { id: string } }>('/users/:id/photo', { schema: { params: userId } }, async (request, reply) => {
      const { rows } = await db.query<{ photo: Buffer | null }>('SELECT photo FROM call_cards WHERE user_id = $1', [request.params.id]);
      if (!rows[0]?.photo) throw new ApiError(404, 'not_found', 'مفيش صورة.');
      return reply.type('image/jpeg').send(rows[0].photo);
    });

    secure.delete<{ Params: { id: string } }>('/users/:id/call-card', { schema: { params: userId } }, async (request, reply) => {
      await transaction(db, async (tx) => {
        const { rows } = await tx.query('DELETE FROM call_cards WHERE user_id = $1 RETURNING job, company, photo IS NOT NULL AS photo', [request.params.id]);
        if (rows[0]) await audit(tx, request.admin.id, 'user.card.remove', request.params.id, rows[0]);
      });
      return reply.code(204).send();
    });

    secure.patch<{ Params: { id: string }; Body: { status?: string; plan?: string } }>(
      '/users/:id',
      {
        schema: {
          params: userId,
          body: { type: 'object', minProperties: 1, additionalProperties: false, properties: { status: { enum: ['active', 'suspended'] }, plan: { enum: ['free', 'paid', 'business'] } } },
        },
      },
      async (request) =>
        transaction(db, async (tx) => {
          const { status, plan } = request.body;
          const { rows } = await tx.query(
            'UPDATE users SET status = coalesce($2, status), plan = coalesce($3, plan) WHERE id = $1 RETURNING id, status, plan',
            [request.params.id, status ?? null, plan ?? null],
          );
          if (!rows[0]) throw new ApiError(404, 'not_found', 'الحساب ده مش موجود.');
          if (status === 'suspended') await tx.query('DELETE FROM user_sessions WHERE user_id = $1', [request.params.id]);
          await audit(tx, request.admin.id, 'user.update', request.params.id, request.body);
          return rows[0];
        }),
    );

    secure.get<{ Querystring: { filter: string; page: number } }>(
      '/reports',
      { schema: { querystring: { type: 'object', properties: { filter: { enum: ['all', 'open', 'scam', 'rejected'], default: 'open' }, page } } } },
      async (request) => {
        const [list, counts] = await Promise.all([
          db.query(
            `SELECT c.phone, c.status, c.decided_at AS "decidedAt", min(r.created_at) AS "firstAt", count(*)::int AS reporters,
               count(*) FILTER (WHERE r.new_account)::int AS "newAccounts",
               (SELECT json_agg(x ORDER BY x.count DESC, x.reason) FROM (SELECT reason, count(*)::int AS count FROM reports WHERE phone = c.phone GROUP BY reason) x) AS reasons
             FROM report_cases c JOIN reports r ON r.phone = c.phone
             WHERE $1 = 'all' OR c.status = $1
             GROUP BY c.phone ORDER BY (c.status = 'open') DESC, bool_or(r.reason = 'threat') DESC, count(*) DESC, c.phone
             LIMIT ${PAGE} OFFSET $2`,
            [request.query.filter, (request.query.page - 1) * PAGE],
          ),
          db.query<{ status: string; n: number }>('SELECT status, count(*)::int AS n FROM report_cases GROUP BY status'),
        ]);
        const by = Object.fromEntries(counts.rows.map((r) => [r.status, r.n]));
        const all = counts.rows.reduce((sum, r) => sum + r.n, 0);
        return { pageSize: PAGE, total: request.query.filter === 'all' ? all : (by[request.query.filter] ?? 0), open: by.open ?? 0, reports: list.rows };
      },
    );

    secure.put<{ Params: { phone: string }; Body: { status: string } }>(
      '/reports/:phone',
      { schema: { body: { type: 'object', required: ['status'], additionalProperties: false, properties: { status: { enum: ['open', 'scam', 'rejected'] } } } } },
      async (request) =>
        transaction(db, async (tx) => {
          const { status } = request.body;
          const { rows } = await tx.query(
            `UPDATE report_cases SET status = $2, decided_at = CASE WHEN $2 = 'open' THEN NULL ELSE now() END WHERE phone = $1 RETURNING phone, status`,
            [request.params.phone, status],
          );
          if (!rows[0]) throw new ApiError(404, 'not_found', 'البلاغ ده مش موجود.');
          await audit(tx, request.admin.id, 'report.decide', request.params.phone, { status });
          return rows[0];
        }),
    );
  });
}
