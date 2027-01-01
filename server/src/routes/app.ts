import type { FastifyInstance, FastifyRequest } from 'fastify';
import type { CodeService } from '../codes.ts';
import type { Config } from '../config.ts';
import { decrypt, encrypt, hashToken, keyedHash, newToken } from '../crypto.ts';
import { transaction, type Db, type Tx } from '../db.ts';
import { ApiError } from '../errors.ts';
import { cleanName, groupNames } from '../names.ts';
import { Otp } from '../otp.ts';
import { canRegister, parsePhone, type Phone } from '../phone.ts';

interface User {
  id: string; phone: string; phone_hash: Buffer; country: string; display_name: string | null;
  plan: string; status: string; show_name_on_call: boolean; searchable: boolean; share_names: boolean;
  has_call_card: boolean; show_views: boolean; waiting_requests: number;
}
interface CallCard { job: string | null; company: string | null; photo: string | null }
declare module 'fastify' {
  interface FastifyRequest { user: User }
}

const REASONS = ['scam', 'spam', 'ads', 'threat', 'impersonation'];
const REOPEN_AFTER = 5;
/** Uploads hold this lock shared and removals hold it exclusively, so a removed number cannot be re-added midway. */
const NAMES_LOCK = 7101;

/** Requests from suspended people and confirmed scammers are never shown. */
const REAL_REQUEST = `f.status = 'active' AND f.display_name IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM report_cases c WHERE c.phone = f.phone AND c.status = 'scam')`;
const USER_EXTRAS = `EXISTS (SELECT 1 FROM call_cards k WHERE k.user_id = u.id) AS has_call_card,
  (SELECT count(*)::int FROM name_requests q JOIN users f ON f.id = q.from_id WHERE q.to_id = u.id AND q.status = 'pending' AND ${REAL_REQUEST}) AS waiting_requests`;
/** Base64 of a file that starts like a JPEG, up to 64 KB: the other phone fetches it while it is ringing. */
const PHOTO = { type: 'string', maxLength: 87_384, pattern: '^/9j/(?:[A-Za-z0-9+/]{4})*(?:[A-Za-z0-9+/]{2}==|[A-Za-z0-9+/]{3}=)?$' };
/** Postgres breaks base64 into lines. */
const PHOTO_TEXT = `translate(encode(k.photo, 'base64'), E'\\n', '')`;

const str = (maxLength: number, minLength = 1) => ({ type: 'string', minLength, maxLength });
const body = (required: string[], properties: Record<string, object>) => ({
  body: { type: 'object', required, properties, additionalProperties: false },
});

export async function appRoutes(app: FastifyInstance, { db, config, codes }: { db: Db; config: Config; codes: CodeService | null }) {
  const otp = new Otp(db, config, codes);
  const phoneHash = (e164: string) => keyedHash(config.phonePepper, 'phone', e164);

  const readPhone = (input: string, country?: string): Phone => {
    const phone = parsePhone(input, country);
    if (!phone) throw new ApiError(400, 'phone_invalid', 'الرقم مش صحيح.');
    return phone;
  };

  const removeNumber = async (tx: Tx, hash: Buffer) => {
    await tx.query('SELECT pg_advisory_xact_lock($1)', [NAMES_LOCK]);
    await tx.query('INSERT INTO optouts (phone_hash) VALUES ($1) ON CONFLICT DO NOTHING', [hash]);
    await tx.query('DELETE FROM shared_names WHERE subject_hash = $1', [hash]);
    await tx.query('DELETE FROM users WHERE phone_hash = $1', [hash]);
  };

  const authenticate = async (request: FastifyRequest) => {
    const token = /^Bearer (.+)$/.exec(request.headers.authorization ?? '')?.[1];
    if (!token) throw new ApiError(401, 'login_required', 'سجّل دخولك الأول.');
    const { rows } = await db.query<User>(
      `SELECT u.*, ${USER_EXTRAS} FROM user_sessions s JOIN users u ON u.id = s.user_id WHERE s.token_hash = $1 AND s.expires_at > now()`,
      [hashToken(token)],
    );
    const user = rows[0];
    if (!user) throw new ApiError(401, 'login_required', 'سجّل دخولك الأول.');
    if (user.status !== 'active') throw new ApiError(403, 'suspended', 'الحساب موقوف.');
    request.user = user;
    await db.query(`UPDATE users SET last_seen_at = now() WHERE id = $1 AND last_seen_at < now() - interval '5 minutes'`, [user.id]);
  };

  // ---- Login, and removal without an account ----
  const phoneBody = { phone: str(30), country: { type: 'string', pattern: '^[A-Z]{2}$' } };
  type PhoneBody = { phone: string; country?: string };
  const codeBody = { ...phoneBody, code: { type: 'string', pattern: '^\\d{6}$' } };
  const codeLimit = { rateLimit: { max: 10, timeWindow: '1 hour' } };
  const verifyLimit = { rateLimit: { max: 30, timeWindow: '1 hour' } };

  app.post<{ Body: PhoneBody }>('/auth/start', { schema: body(['phone'], phoneBody), config: codeLimit }, async (request) => {
    const phone = readPhone(request.body.phone, request.body.country);
    if (!canRegister(phone)) throw new ApiError(400, 'country_unsupported', 'التطبيق لسه مش متاح في البلد دي.');
    return { sent: true, devCode: await otp.send(phone.e164, phoneHash(phone.e164), 'login') };
  });

  app.post<{ Body: PhoneBody & { code: string } }>('/auth/verify', { schema: body(['phone', 'code'], codeBody), config: verifyLimit }, async (request) => {
    const phone = readPhone(request.body.phone, request.body.country);
    if (!canRegister(phone)) throw new ApiError(400, 'country_unsupported', 'التطبيق لسه مش متاح في البلد دي.');
    const hash = phoneHash(phone.e164);
    await otp.verify(phone.e164, hash, 'login', request.body.code);
    const token = newToken();
    const user = await transaction(db, async (tx) => {
      const { rows } = await tx.query<User & { created: boolean }>(
        `INSERT INTO users (phone, phone_hash, country) VALUES ($1, $2, $3)
         ON CONFLICT (phone) DO UPDATE SET last_seen_at = now() RETURNING *, (xmax = 0) AS created`,
        [phone.e164, hash, phone.country],
      );
      const row = rows[0]!;
      if (row.status !== 'active') throw new ApiError(403, 'suspended', 'الحساب موقوف.');
      await tx.query('DELETE FROM optouts WHERE phone_hash = $1', [hash]);
      await tx.query(`INSERT INTO user_sessions (token_hash, user_id, expires_at) VALUES ($1, $2, now() + interval '180 days')`, [hashToken(token), row.id]);
      return row;
    });
    return { token, isNew: user.created };
  });

  app.post<{ Body: PhoneBody }>('/optout/start', { schema: body(['phone'], phoneBody), config: codeLimit }, async (request) => {
    const phone = readPhone(request.body.phone, request.body.country);
    if (!canRegister(phone)) throw new ApiError(400, 'country_unsupported', 'التطبيق لسه مش متاح في البلد دي.');
    return { sent: true, devCode: await otp.send(phone.e164, phoneHash(phone.e164), 'optout') };
  });

  app.post<{ Body: PhoneBody & { code: string } }>('/optout/confirm', { schema: body(['phone', 'code'], codeBody), config: verifyLimit }, async (request) => {
    const phone = readPhone(request.body.phone, request.body.country);
    const hash = phoneHash(phone.e164);
    await otp.verify(phone.e164, hash, 'optout', request.body.code);
    await transaction(db, async (tx) => {
      // Removing a suspended account would let its owner sign up again with a clean record.
      const { rows } = await tx.query(`SELECT 1 FROM users WHERE phone_hash = $1 AND status = 'suspended' FOR UPDATE`, [hash]);
      if (rows.length) throw new ApiError(403, 'suspended', 'الحساب موقوف. كلّم الدعم عشان تمسحه.');
      await removeNumber(tx, hash);
    });
    return { removed: true };
  });

  // ---- Everything below needs a signed-in user ----
  await app.register(async (secure) => {
    secure.decorateRequest('user', null as unknown as User);
    secure.addHook('onRequest', authenticate);

    const profile = (u: User) => ({
      phone: u.phone, country: u.country, displayName: u.display_name, plan: u.plan,
      showNameOnCall: u.show_name_on_call, searchable: u.searchable, shareNames: u.share_names, callCard: u.has_call_card,
      showViews: u.show_views, waitingRequests: u.waiting_requests,
    });

    secure.post('/auth/logout', async (request, reply) => {
      await db.query('DELETE FROM user_sessions WHERE token_hash = $1', [hashToken(request.headers.authorization!.slice(7))]);
      return reply.code(204).send();
    });

    secure.get('/me', async (request) => profile(request.user));

    type MePatch = { displayName?: string; showNameOnCall?: boolean; searchable?: boolean };
    secure.patch<{ Body: MePatch }>(
      '/me',
      { schema: body([], { displayName: str(200), showNameOnCall: { type: 'boolean' }, searchable: { type: 'boolean' } }) },
      async (request) => {
        const { displayName, showNameOnCall, searchable } = request.body;
        const name = displayName === undefined ? null : cleanName(displayName);
        if (displayName !== undefined && !name) throw new ApiError(400, 'name_invalid', 'اكتب اسم صحيح.');
        const { rows } = await db.query<User>(
          `UPDATE users u SET display_name = coalesce($2, display_name), show_name_on_call = coalesce($3, show_name_on_call),
             searchable = coalesce($4, searchable) WHERE id = $1 RETURNING u.*, ${USER_EXTRAS}`,
          [request.user.id, name, showNameOnCall ?? null, searchable ?? null],
        );
        return profile(rows[0]!);
      },
    );

    // ---- Photo, job and company next to the name when calling. Off until the user turns it on. ----
    const callCard = async (userId: string): Promise<CallCard | null> => {
      const { rows } = await db.query<CallCard>(`SELECT k.job, k.company, ${PHOTO_TEXT} AS photo FROM call_cards k WHERE k.user_id = $1`, [userId]);
      return rows[0] ?? null;
    };

    secure.get('/me/call-card', async (request) => ({ card: await callCard(request.user.id) }));

    /** Turns it on, or replaces what is shown. */
    secure.put<{ Body: { job?: string; company?: string; photo?: string } }>(
      '/me/call-card',
      {
        config: { rateLimit: { max: 50, timeWindow: '1 day', keyGenerator: (r: FastifyRequest) => r.user.id, hook: 'preHandler' } },
        schema: body([], { job: str(200), company: str(200), photo: PHOTO }),
      },
      async (request, reply) => {
        const { job, company, photo } = request.body;
        await db.query(
          `INSERT INTO call_cards (user_id, job, company, photo) VALUES ($1, $2, $3, $4)
           ON CONFLICT (user_id) DO UPDATE SET job = excluded.job, company = excluded.company, photo = excluded.photo, updated_at = now()`,
          [request.user.id, job ? cleanName(job) : null, company ? cleanName(company) : null, photo ? Buffer.from(photo, 'base64') : null],
        );
        return reply.code(204).send();
      },
    );

    /** Turns it off, which also removes it from the server. */
    secure.delete('/me/call-card', async (request, reply) => {
      await db.query('DELETE FROM call_cards WHERE user_id = $1', [request.user.id]);
      return reply.code(204).send();
    });

    secure.delete('/me', async (request, reply) => {
      await transaction(db, (tx) => removeNumber(tx, request.user.phone_hash));
      return reply.code(204).send();
    });

    secure.get('/me/export', { config: { rateLimit: { max: 5, timeWindow: '1 day', keyGenerator: (r: FastifyRequest) => r.user.id, hook: 'preHandler' } } }, async (request) => {
      const names = await db.query<{ name_enc: Buffer; updated_at: Date }>('SELECT name_enc, updated_at FROM shared_names WHERE owner_id = $1', [request.user.id]);
      const reports = await db.query('SELECT phone, reason, created_at AS "createdAt" FROM reports WHERE reporter_id = $1 ORDER BY id', [request.user.id]);
      const views = await db.query(
        `SELECT u.phone, v.viewed_at AS "viewedAt" FROM profile_views v JOIN users u ON u.id = v.viewed_id WHERE v.viewer_id = $1 ORDER BY v.viewed_at`, [request.user.id]);
      // Only the accepted ones: a list of the rest would tell who uses the app.
      const requests = await db.query(
        `SELECT u.phone, q.created_at AS "createdAt" FROM name_requests q JOIN users u ON u.id = q.to_id WHERE q.from_id = $1 AND q.status = 'accepted' ORDER BY q.created_at`, [request.user.id]);
      return {
        profile: profile(request.user),
        callCard: await callCard(request.user.id),
        sharedNames: names.rows.map((r) => ({ name: decrypt(config.namesKey, r.name_enc), updatedAt: r.updated_at })),
        reports: reports.rows,
        viewedNumbers: views.rows,
        acceptedRequests: requests.rows,
      };
    });

    // ---- One-time consent, then names flow without any per-person request ----
    secure.put<{ Body: { enabled: boolean; consentVersion?: string } }>(
      '/sharing',
      { schema: body(['enabled'], { enabled: { type: 'boolean' }, consentVersion: str(40) }) },
      async (request) => {
        const { enabled, consentVersion } = request.body;
        if (enabled && !consentVersion) throw new ApiError(400, 'consent_missing', 'لازم نسخة نص الموافقة.');
        await transaction(db, async (tx) => {
          await tx.query(
            `UPDATE users SET share_names = $2, share_consent_at = CASE WHEN $2 THEN now() END, share_consent_version = $3 WHERE id = $1`,
            [request.user.id, enabled, enabled ? consentVersion : null],
          );
          if (!enabled) await tx.query('DELETE FROM shared_names WHERE owner_id = $1', [request.user.id]);
        });
        return { shareNames: enabled };
      },
    );

    /** Replaces everything this user shares with the list sent. */
    secure.put<{ Body: { contacts: { phone: string; name: string }[] } }>(
      '/names',
      {
        bodyLimit: 2 * 1024 * 1024,
        schema: body(['contacts'], {
          contacts: { type: 'array', maxItems: 10_000, items: { type: 'object', required: ['phone', 'name'], properties: { phone: str(40, 0), name: str(300, 0) } } },
        }),
      },
      async (request) => {
        const names = new Map<string, { hash: Buffer; name: string }>();
        for (const contact of request.body.contacts) {
          const phone = parsePhone(contact.phone, request.user.country);
          const name = cleanName(contact.name);
          if (!phone || !name || phone.e164 === request.user.phone) continue;
          names.set(phone.e164, { hash: phoneHash(phone.e164), name });
        }
        const list = [...names.values()];
        const saved = await transaction(db, async (tx) => {
          await tx.query('SELECT pg_advisory_xact_lock_shared($1)', [NAMES_LOCK]);
          // Locks the row, so consent cannot be withdrawn between this check and the insert.
          const { rows } = await tx.query<{ share_names: boolean }>('SELECT share_names FROM users WHERE id = $1 FOR UPDATE', [request.user.id]);
          if (!rows[0]?.share_names) throw new ApiError(403, 'consent_required', 'لازم توافق على مشاركة الأسماء الأول.');
          await tx.query('DELETE FROM shared_names WHERE owner_id = $1', [request.user.id]);
          const { rowCount } = await tx.query(
            `INSERT INTO shared_names (owner_id, subject_hash, name_enc)
             SELECT $1, t.hash, t.name FROM unnest($2::bytea[], $3::bytea[]) AS t(hash, name)
             WHERE NOT EXISTS (SELECT 1 FROM optouts o WHERE o.phone_hash = t.hash)`,
            [request.user.id, list.map((n) => n.hash), list.map((n) => encrypt(config.namesKey, n.name))],
          );
          return rowCount ?? 0;
        });
        return { saved };
      },
    );

    /** What other people call me: names and counts only. Who wrote each name never leaves the server. */
    secure.get('/names/mine', async (request) => {
      const { rows } = await db.query<{ name_enc: Buffer }>(
        `SELECT s.name_enc FROM shared_names s JOIN users u ON u.id = s.owner_id
         WHERE s.subject_hash = $1 AND u.status = 'active' AND u.share_names`,
        [request.user.phone_hash],
      );
      return { total: rows.length, names: groupNames(rows.map((r) => decrypt(config.namesKey, r.name_enc))) };
    });

    // ---- Caller ID ----
    /**
     * One request with everything the call pop-up shows. `call` honours "show my name when I call" and
     * `search` honours "show me in search"; the server cannot prove a call is really ringing, hence the daily cap.
     */
    secure.get<{ Querystring: { phone: string; context: 'call' | 'search' } }>(
      '/lookup',
      {
        config: { rateLimit: { max: 500, timeWindow: '1 day', keyGenerator: (r: FastifyRequest) => r.user.id, hook: 'preHandler' } },
        schema: { querystring: { type: 'object', required: ['phone', 'context'], properties: { phone: str(40), context: { enum: ['call', 'search'] } } } },
      },
      async (request) => {
        const phone = parsePhone(request.query.phone, request.user.country);
        if (!phone) return { kind: 'unknown', name: null, reason: null, scam: null, card: null };
        const { rows } = await db.query<{ name: string | null; plan: string | null; reason: string | null; scam: { top: string; reporters: number } | null; card: CallCard | null }>(
          `SELECT u.display_name AS name, u.plan, r.reason,
             CASE WHEN k.user_id IS NOT NULL THEN json_build_object('job', k.job, 'company', k.company, 'photo', ${PHOTO_TEXT}) END AS card,
             (SELECT json_build_object('top', mode() WITHIN GROUP (ORDER BY p.reason), 'reporters', count(*))
              FROM report_cases c JOIN reports p ON p.phone = c.phone WHERE c.phone = $1 AND c.status = 'scam' GROUP BY c.phone) AS scam
           FROM (SELECT 1) one
           LEFT JOIN users u ON u.phone = $1 AND u.status = 'active'
             AND (u.plan = 'business' OR CASE WHEN $2 = 'call' THEN u.show_name_on_call ELSE u.searchable END
               OR EXISTS (SELECT 1 FROM name_requests q WHERE q.from_id = $4 AND q.to_id = u.id AND q.status = 'accepted'))
           LEFT JOIN call_cards k ON $2 = 'call' AND k.user_id = u.id AND (u.show_name_on_call OR u.plan = 'business')
           LEFT JOIN call_reasons r ON $2 = 'call' AND r.caller_id = u.id AND r.callee_hash = $3 AND r.expires_at > now()`,
          [phone.e164, request.query.context, request.user.phone_hash, request.user.id],
        );
        if (request.query.context === 'search' && request.user.show_views) {
          // Reads the viewer's choice again, so that turning it off midway leaves nothing behind.
          await db.query(
            `INSERT INTO profile_views (viewer_id, viewed_id)
             SELECT me.id, u.id FROM users me JOIN users u ON u.phone = $2 AND u.status = 'active' AND u.show_views AND u.id <> me.id
             WHERE me.id = $1 AND me.show_views FOR SHARE OF me, u
             ON CONFLICT (viewer_id, viewed_id) DO UPDATE SET viewed_at = now()`,
            [request.user.id, phone.e164],
          );
        }
        const row = rows[0]!;
        const kind = row.scam ? 'scam' : !row.name ? 'unknown' : row.plan === 'business' ? 'business' : 'person';
        return { kind, name: row.scam ? null : row.name, reason: row.scam ? null : row.reason, scam: row.scam, card: row.scam || !row.name ? null : row.card };
      },
    );

    /** The caller sends this just before dialling; the other side sees it on their pop-up. */
    secure.post<{ Body: { phone: string; reason: string } }>(
      '/calls/reason',
      { schema: body(['phone', 'reason'], { phone: str(40), reason: str(200) }), config: { rateLimit: { max: 100, timeWindow: '1 day', keyGenerator: (r: FastifyRequest) => r.user.id, hook: 'preHandler' } } },
      async (request, reply) => {
        const phone = readPhone(request.body.phone, request.user.country);
        const reason = cleanName(request.body.reason, 80);
        if (!reason) throw new ApiError(400, 'reason_invalid', 'اكتب سبب المكالمة.');
        await db.query(
          `INSERT INTO call_reasons (caller_id, callee_hash, reason, expires_at) VALUES ($1, $2, $3, now() + interval '3 minutes')
           ON CONFLICT (caller_id, callee_hash) DO UPDATE SET reason = excluded.reason, expires_at = excluded.expires_at`,
          [request.user.id, phoneHash(phone.e164), reason],
        );
        return reply.code(204).send();
      },
    );

    // ---- Who looked at my number. Works both ways: those who hide do not see others either. ----
    secure.put<{ Body: { enabled: boolean; consentVersion?: string } }>(
      '/me/views',
      { schema: body(['enabled'], { enabled: { type: 'boolean' }, consentVersion: str(40) }) },
      async (request) => {
        const { enabled, consentVersion } = request.body;
        if (enabled && !consentVersion) throw new ApiError(400, 'consent_missing', 'لازم نسخة نص الموافقة.');
        await transaction(db, async (tx) => {
          await tx.query(
            'UPDATE users SET show_views = $2, views_consent_at = CASE WHEN $2 THEN now() END, views_consent_version = $3 WHERE id = $1',
            [request.user.id, enabled, enabled ? consentVersion : null],
          );
          if (!enabled) await tx.query('DELETE FROM profile_views WHERE viewer_id = $1 OR viewed_id = $1', [request.user.id]);
        });
        return { showViews: enabled };
      },
    );

    secure.get('/me/views', async (request) => {
      if (!request.user.show_views) return { views: [] };
      const { rows } = await db.query(
        `SELECT u.display_name AS name, v.viewed_at AS "viewedAt" FROM profile_views v JOIN users u ON u.id = v.viewer_id
         WHERE v.viewed_id = $1 AND u.status = 'active' AND u.show_views AND u.display_name IS NOT NULL AND v.viewed_at > now() - interval '30 days'
         ORDER BY v.viewed_at DESC LIMIT 100`,
        [request.user.id],
      );
      return { views: rows };
    });

    // ---- Asking a number to say who it is ----
    /** The answer is always the same, so it cannot be used to find out who has the app or who refused. */
    secure.post<{ Body: { phone: string } }>(
      '/requests',
      { schema: body(['phone'], { phone: str(40) }), config: { rateLimit: { max: 10, timeWindow: '1 day', keyGenerator: (r: FastifyRequest) => r.user.id, hook: 'preHandler' } } },
      async (request, reply) => {
        const phone = readPhone(request.body.phone, request.user.country);
        if (phone.e164 === request.user.phone) throw new ApiError(400, 'request_self', 'ده رقمك إنت.');
        if (!request.user.display_name) throw new ApiError(400, 'name_missing', 'اكتب اسمك الأول، عشان يعرف مين بيسأل.');
        await db.query(
          `INSERT INTO name_requests (from_id, to_id) SELECT $1, id FROM users WHERE phone = $2 AND status = 'active'
           ON CONFLICT (from_id, to_id) DO UPDATE SET created_at = now() WHERE name_requests.status = 'pending'`,
          [request.user.id, phone.e164],
        );
        return reply.code(204).send();
      },
    );

    secure.get('/requests', async (request) => {
      const { rows } = await db.query(
        `SELECT q.id, f.display_name AS name, f.phone, q.status = 'accepted' AS accepted FROM name_requests q JOIN users f ON f.id = q.from_id
         WHERE q.to_id = $1 AND q.status <> 'refused' AND ${REAL_REQUEST} ORDER BY q.status = 'accepted', q.created_at DESC LIMIT 100`,
        [request.user.id],
      );
      return { requests: rows };
    });

    /** An acceptance can be taken back later the same way. */
    secure.put<{ Params: { id: string }; Body: { accept: boolean } }>(
      '/requests/:id',
      { schema: { ...body(['accept'], { accept: { type: 'boolean' } }), params: { type: 'object', properties: { id: { type: 'string', pattern: '^[0-9a-f-]{36}$' } } } } },
      async (request, reply) => {
        const { rowCount } = await db.query(
          `UPDATE name_requests SET status = $3 WHERE id::text = $1 AND to_id = $2 AND status <> 'refused'`,
          [request.params.id, request.user.id, request.body.accept ? 'accepted' : 'refused'],
        );
        if (!rowCount) throw new ApiError(404, 'request_gone', 'الطلب ده مبقاش موجود.');
        return reply.code(204).send();
      },
    );

    // ---- Reports ----
    secure.post<{ Body: { phone: string; reason: string } }>(
      '/reports',
      { schema: body(['phone', 'reason'], { phone: str(40), reason: { enum: REASONS } }), config: { rateLimit: { max: 50, timeWindow: '1 day', keyGenerator: (r: FastifyRequest) => r.user.id, hook: 'preHandler' } } },
      async (request, reply) => {
        const phone = readPhone(request.body.phone, request.user.country);
        if (phone.e164 === request.user.phone) throw new ApiError(400, 'report_self', 'مينفعش تبلّغ عن رقمك.');
        await transaction(db, async (tx) => {
          await tx.query('INSERT INTO report_cases (phone) VALUES ($1) ON CONFLICT DO NOTHING', [phone.e164]);
          await tx.query('SELECT 1 FROM report_cases WHERE phone = $1 FOR UPDATE', [phone.e164]);
          await tx.query(
            `INSERT INTO reports (phone, reporter_id, reason, new_account)
             SELECT $1, id, $3, created_at > now() - interval '3 days' FROM users WHERE id = $2
             ON CONFLICT (phone, reporter_id) DO UPDATE SET reason = excluded.reason`,
            [phone.e164, request.user.id, request.body.reason],
          );
          // A rejected number goes back to review once enough new people report it.
          await tx.query(
            `UPDATE report_cases c SET status = 'open', decided_at = NULL WHERE phone = $1 AND status = 'rejected'
             AND (SELECT count(*) FROM reports r WHERE r.phone = c.phone AND r.created_at > c.decided_at) >= $2`,
            [phone.e164, REOPEN_AFTER],
          );
        });
        return reply.code(204).send();
      },
    );

    secure.delete<{ Params: { phone: string } }>('/reports/:phone', async (request, reply) => {
      const phone = readPhone(request.params.phone, request.user.country);
      await transaction(db, async (tx) => {
        await tx.query('SELECT 1 FROM report_cases WHERE phone = $1 FOR UPDATE', [phone.e164]);
        await tx.query('DELETE FROM reports WHERE phone = $1 AND reporter_id = $2', [phone.e164, request.user.id]);
        await tx.query(`DELETE FROM report_cases c WHERE phone = $1 AND status = 'open' AND NOT EXISTS (SELECT 1 FROM reports r WHERE r.phone = c.phone)`, [phone.e164]);
      });
      return reply.code(204).send();
    });
  });
}
