import assert from 'node:assert/strict';
import { test } from 'node:test';
import { world } from './helpers.ts';

const { app, call, db, signUp, adminCookie } = await world();
const cookie = await adminCookie();
const phone = (n: number) => `+2010012300${String(n).padStart(2, '0')}`;
const SCAMMER = '+201101230099';
const tokens: string[] = [];
for (let i = 0; i < 6; i++) tokens.push(await signUp(phone(i), `مستخدم ${i}`));
const lookup = async () => (await call('GET', `/v1/lookup?phone=${encodeURIComponent(SCAMMER)}&context=call`, { token: tokens[0] })).body;

test('every admin route needs an admin session', async () => {
  for (const [method, url] of [['GET', '/me'], ['GET', '/overview'], ['GET', '/users'], ['GET', '/reports'], ['PATCH', `/users/${crypto.randomUUID()}`], ['PUT', '/reports/x'], ['GET', `/users/${crypto.randomUUID()}/photo`], ['DELETE', `/users/${crypto.randomUUID()}/call-card`], ['POST', '/logout']] as const) {
    assert.equal((await call(method, `/admin/api${url}`)).status, 401, url);
    assert.equal((await call(method, `/admin/api${url}`, { token: tokens[0] })).status, 401, `${url} with a user token`);
  }
  assert.equal((await call('POST', '/admin/api/login', { body: { email: 'admin@example.com', password: 'nope' } })).status, 401);
  assert.equal((await call('POST', '/admin/api/login', { body: { email: 'none@example.com', password: 'nope' } })).status, 401);
});

test('reports warn nobody until an admin decides', async () => {
  for (const token of tokens.slice(0, 3)) assert.equal((await call('POST', '/v1/reports', { token, body: { phone: SCAMMER, reason: 'scam' } })).status, 204);
  await call('POST', '/v1/reports', { token: tokens[0], body: { phone: SCAMMER, reason: 'impersonation' } });
  assert.equal((await lookup()).kind, 'unknown');

  const { body } = await call('GET', '/admin/api/reports', { cookie });
  assert.equal(body.open, 1);
  assert.equal(body.reports[0].reporters, 3, 'one report per person');
  assert.equal(body.reports[0].newAccounts, 3);
  assert.deepEqual(body.reports[0].reasons, [{ reason: 'scam', count: 2 }, { reason: 'impersonation', count: 1 }]);

  assert.equal((await call('PUT', `/admin/api/reports/${encodeURIComponent(SCAMMER)}`, { cookie, body: { status: 'scam' } })).status, 200);
  assert.deepEqual(await lookup(), { kind: 'scam', name: null, reason: null, scam: { top: 'scam', reporters: 3 }, card: null });
});

test('a rejected number returns to review after five new reporters', async () => {
  await call('PUT', `/admin/api/reports/${encodeURIComponent(SCAMMER)}`, { cookie, body: { status: 'rejected' } });
  assert.equal((await lookup()).kind, 'unknown');
  const status = async () => (await db.query('SELECT status FROM report_cases WHERE phone = $1', [SCAMMER])).rows[0].status;
  await db.query('DELETE FROM reports');
  for (const [i, token] of tokens.slice(0, 5).entries()) {
    assert.equal(await status(), 'rejected', `after ${i}`);
    await call('POST', '/v1/reports', { token, body: { phone: SCAMMER, reason: 'spam' } });
  }
  assert.equal(await status(), 'open');
  for (const token of tokens.slice(0, 5)) await call('DELETE', `/v1/reports/${encodeURIComponent(SCAMMER)}`, { token });
  assert.equal((await db.query('SELECT 1 FROM report_cases')).rowCount, 0, 'withdrawn reports leave nothing behind');
});

test('users: masked, searchable, suspendable, logged', async () => {
  const all = (await call('GET', '/admin/api/users', { cookie })).body;
  assert.equal(all.total, 6);
  assert.ok(all.users.every((u: { phone: string }) => u.phone.includes('•••')));
  const search = async (q: string) => (await call('GET', `/admin/api/users?q=${encodeURIComponent(q)}`, { cookie })).body.total;
  assert.equal(await search('مستخدم 3'), 1);
  assert.equal(await search('01001230004'), 1);
  assert.equal(await search('%'), 0, 'wildcards are literal');
  assert.equal(await search('04'), 0, 'too few digits');

  const target = (await call('GET', '/admin/api/users?q=3004', { cookie })).body.users[0] ?? all.users.find((u: { name: string }) => u.name === 'مستخدم 4');
  assert.equal((await call('PATCH', `/admin/api/users/${target.id}`, { cookie, body: { status: 'suspended' } })).status, 200);
  assert.equal((await call('GET', '/v1/me', { token: tokens[4] })).status, 401);
  await db.query('DELETE FROM otp_codes');
  const { body } = await call('POST', '/v1/auth/start', { body: { phone: phone(4) } });
  assert.equal((await call('POST', '/v1/auth/verify', { body: { phone: phone(4), code: body.devCode } })).status, 403);
  await db.query('DELETE FROM otp_codes');
  const out = await call('POST', '/v1/optout/start', { body: { phone: phone(4) } });
  assert.equal((await call('POST', '/v1/optout/confirm', { body: { phone: phone(4), code: out.body.devCode } })).status, 403, 'no clean slate by removal');
  assert.equal((await db.query(`SELECT 1 FROM audit_log WHERE action = 'user.update' AND target = $1`, [target.id])).rowCount, 1);
});

test('call cards can be seen and taken down', async () => {
  const jpeg = Buffer.from([0xff, 0xd8, 0xff, 1, 2, 3]);
  await call('PUT', '/v1/me/call-card', { token: tokens[2], body: { company: 'بنك', photo: jpeg.toString('base64') } });
  const list = async () => (await call('GET', '/admin/api/users?filter=card', { cookie })).body;
  const { total, users } = await list();
  assert.equal(total, 1);
  assert.deepEqual([users[0].name, users[0].card.company, users[0].card.photo], ['مستخدم 2', 'بنك', true]);
  const photo = await app.inject({ url: `/admin/api/users/${users[0].id}/photo`, headers: { cookie } });
  assert.equal(photo.headers['content-type'], 'image/jpeg');
  assert.deepEqual(photo.rawPayload, jpeg);
  assert.equal((await call('DELETE', `/admin/api/users/${users[0].id}/call-card`, { cookie })).status, 204);
  assert.equal((await list()).total, 0);
  assert.equal((await db.query(`SELECT 1 FROM audit_log WHERE action = 'user.card.remove'`)).rowCount, 1);
});

test('overview adds up', async () => {
  await db.query(`UPDATE users SET plan = 'business', created_at = now() - interval '2 days' WHERE phone = $1`, [phone(0)]);
  const o = (await call('GET', '/admin/api/overview', { cookie })).body;
  assert.equal(o.users, 6);
  assert.equal(o.newToday, 5);
  assert.equal(o.activeToday, 6);
  assert.equal(o.businesses, 1);
  assert.equal(o.suspended, 1);
  assert.equal(o.days.length, 14);
  assert.equal(o.days.at(-1).count, 5);
  assert.equal(o.days.reduce((s: number, d: { count: number }) => s + d.count, 0), 6);
  assert.deepEqual(o.countries, [{ country: 'EG', count: 6 }]);
});

test('the server survives losing its database connections', async () => {
  await db.query(`SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = current_database() AND pid <> pg_backend_pid()`);
  await new Promise((resolve) => setTimeout(resolve, 50));
  assert.equal((await call('GET', '/health')).status, 200);
});

test('logout ends the session', async () => {
  assert.equal((await call('POST', '/admin/api/logout', { cookie })).status, 204);
  assert.equal((await call('GET', '/admin/api/me', { cookie })).status, 401);
});
