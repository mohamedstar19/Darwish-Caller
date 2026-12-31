import assert from 'node:assert/strict';
import { test } from 'node:test';
import { world } from './helpers.ts';

const { call, db, signUp } = await world();
const AHMED = '+201001230001', MONA = '+201001230002', KARIM = '+201001230003', OTHER = '+201001230004';

test('login: wrong codes run out, a right code works once', async () => {
  const phone = '+201001239999';
  const { body } = await call('POST', '/v1/auth/start', { body: { phone } });
  assert.match(body.devCode, /^\d{6}$/);
  assert.equal((await call('POST', '/v1/auth/start', { body: { phone } })).status, 429, 'cooldown');
  const wrong = body.devCode === '111111' ? '222222' : '111111';
  assert.equal((await call('POST', '/v1/auth/verify', { body: { phone, code: wrong } })).status, 400);
  const tries = await Promise.all([1, 2].map(() => call('POST', '/v1/auth/verify', { body: { phone, code: body.devCode } })));
  assert.deepEqual(tries.map((t) => t.status).sort(), [200, 400], 'one use, even in parallel');

  await db.query(`UPDATE otp_codes SET last_sent_at = now() - interval '2 minutes'`);
  const again = await call('POST', '/v1/auth/start', { body: { phone } });
  for (let i = 0; i < 5; i++) await call('POST', '/v1/auth/verify', { body: { phone, code: again.body.devCode === '111111' ? '222222' : '111111' } });
  assert.equal((await call('POST', '/v1/auth/verify', { body: { phone, code: again.body.devCode } })).status, 400, 'locked after 5 guesses');
});

test('login: daily limit and countries', async () => {
  const phone = '+201001238888';
  for (let i = 0; i < 5; i++) {
    assert.equal((await call('POST', '/v1/auth/start', { body: { phone } })).status, 200);
    await db.query(`UPDATE otp_codes SET last_sent_at = now() - interval '2 minutes'`);
  }
  assert.equal((await call('POST', '/v1/auth/start', { body: { phone } })).status, 429);
  assert.equal((await call('POST', '/v1/auth/start', { body: { phone: '+447911123456' } })).body.code, 'country_unsupported');
  assert.equal((await call('GET', '/v1/me')).status, 401);
});

test('names: one consent, then the owner sees names and counts but never who', async () => {
  const ahmed = await signUp(AHMED, 'أحمد السيد');
  const mona = await signUp(MONA, 'منى');
  const karim = await signUp(KARIM, 'كريم عادل');
  const contacts = (name: string) => ({ body: { contacts: [{ phone: '01001230001', name }, { phone: 'junk', name: 'x' }, { phone: OTHER, name: 'حد تاني' }] } });

  assert.equal((await call('PUT', '/v1/names', { token: mona, ...contacts('أحمد الشغل') })).body.code, 'consent_required');
  for (const token of [mona, karim]) await call('PUT', '/v1/sharing', { token, body: { enabled: true, consentVersion: 'v1' } });
  assert.equal((await call('PUT', '/v1/names', { token: mona, ...contacts('أحمد الشغل') })).body.saved, 2);
  await call('PUT', '/v1/names', { token: karim, ...contacts('احمد الشغل') });

  const mine = (await call('GET', '/v1/names/mine', { token: ahmed })).body;
  assert.equal(mine.total, 2);
  assert.equal(mine.names[0].count, 2);
  assert.deepEqual(Object.keys(mine.names[0]).sort(), ['count', 'name']);

  const stored = JSON.stringify((await db.query(`SELECT encode(subject_hash, 'escape') h, encode(name_enc, 'escape') n FROM shared_names`)).rows);
  assert.ok(!stored.includes('1001230001') && !stored.includes('الشغل'), 'nothing readable in the database');

  await call('PUT', '/v1/sharing', { token: karim, body: { enabled: false } });
  assert.equal((await call('GET', '/v1/names/mine', { token: ahmed })).body.total, 1, 'withdrawn names disappear');
  assert.equal((await db.query('SELECT 1 FROM shared_names s JOIN users u ON u.id = s.owner_id WHERE u.phone = $1', [KARIM])).rowCount, 0);
});

test('lookup: strangers, privacy switches, call reason and business', async () => {
  const mona = await signUpAgain(MONA);
  const karim = await signUpAgain(KARIM);
  const look = async (phone: string, context = 'call', token = mona) => (await call('GET', `/v1/lookup?phone=${encodeURIComponent(phone)}&context=${context}`, { token })).body;

  assert.equal((await call('POST', '/v1/calls/reason', { token: karim, body: { phone: MONA, reason: 'بخصوص الشقة' } })).status, 204);
  assert.deepEqual(await look('01001230003'), { kind: 'person', name: 'كريم عادل', reason: 'بخصوص الشقة', scam: null, card: null });
  assert.equal((await look(KARIM, 'call', karim)).reason, null, 'only the person called sees the reason');
  assert.equal((await look(OTHER)).kind, 'unknown', 'names other people saved are never used as caller ID');

  await call('PATCH', '/v1/me', { token: karim, body: { showNameOnCall: false } });
  assert.deepEqual(await look(KARIM), { kind: 'unknown', name: null, reason: null, scam: null, card: null });
  assert.equal((await look(KARIM, 'search')).kind, 'person');
  await db.query(`UPDATE users SET plan = 'business' WHERE phone = $1`, [KARIM]);
  assert.equal((await look(KARIM)).kind, 'business');
});

test('call card: off until chosen, shown only on a call, gone when turned off', async () => {
  const mona = await signUpAgain(MONA);
  const omar = await signUp('+201001230005', 'عمر');
  const look = async (context = 'call') => (await call('GET', `/v1/lookup?phone=01001230005&context=${context}`, { token: mona })).body.card;
  const photo = Buffer.concat([Buffer.from([0xff, 0xd8, 0xff]), Buffer.alloc(20_000, 9)]).toString('base64');
  const put = (body: object) => call('PUT', '/v1/me/call-card', { token: omar, body });
  const on = async () => (await call('GET', '/v1/me', { token: omar })).body.callCard;

  assert.equal(await look(), null);
  assert.equal(await on(), false);
  assert.equal((await put({ job: ' مهندس\u202e ', company: 'النور', photo })).status, 204);
  assert.equal(await on(), true);
  assert.deepEqual(await look(), { job: 'مهندس', company: 'النور', photo });
  assert.equal(await look('search'), null, 'only for calls');
  assert.deepEqual((await call('GET', '/v1/me/call-card', { token: omar })).body.card, await look());
  assert.equal((await call('GET', '/v1/me/export', { token: omar })).body.callCard.job, 'مهندس');

  await put({ job: 'مدير' });
  assert.deepEqual(await look(), { job: 'مدير', company: null, photo: null }, 'replaced as a whole');
  for (const bad of [Buffer.from('<svg/>').toString('base64'), `${photo}!`, `/9j/${'A'.repeat(90_000)}`]) assert.equal((await put({ photo: bad })).status, 400);

  assert.equal((await call('PATCH', '/v1/me', { token: omar, body: { showNameOnCall: false } })).body.callCard, true);
  assert.equal(await look(), null, 'never without the name');
  await call('PATCH', '/v1/me', { token: omar, body: { showNameOnCall: true } });
  await db.query(`INSERT INTO report_cases (phone, status) VALUES ('+201001230005', 'scam')`);
  await db.query(`INSERT INTO reports (phone, reason, new_account) VALUES ('+201001230005', 'scam', false)`);
  assert.equal(await look(), null, 'a scammer gets no photo');
  await db.query('DELETE FROM report_cases');
  assert.ok(await look());

  assert.equal((await call('DELETE', '/v1/me/call-card', { token: omar })).status, 204);
  assert.equal(await look(), null);
  await put({ photo });
  await call('DELETE', '/v1/me', { token: omar });
  assert.equal((await db.query('SELECT 1 FROM call_cards')).rowCount, 0, 'deleting the account takes it away');
});

test('removing a number works without an account and blocks later uploads', async () => {
  const mona = await signUpAgain(MONA);
  const { body } = await call('POST', '/v1/optout/start', { body: { phone: OTHER } });
  assert.equal((await call('POST', '/v1/auth/verify', { body: { phone: OTHER, code: body.devCode } })).status, 400, 'a removal code cannot sign in');
  assert.equal((await call('POST', '/v1/optout/confirm', { body: { phone: OTHER, code: body.devCode } })).status, 200);
  assert.equal((await call('PUT', '/v1/names', { token: mona, body: { contacts: [{ phone: OTHER, name: 'تاني' }, { phone: AHMED, name: 'أحمد' }] } })).body.saved, 1);
});

test('deleting an account removes it and everything it shared', async () => {
  const mona = await signUpAgain(MONA);
  const out = (await call('GET', '/v1/me/export', { token: mona })).body;
  assert.deepEqual(out.sharedNames.map((n: { name: string }) => n.name), ['أحمد']);
  assert.equal((await call('DELETE', '/v1/me', { token: mona })).status, 204);
  assert.equal((await call('GET', '/v1/me', { token: mona })).status, 401);
  assert.equal((await db.query('SELECT 1 FROM shared_names')).rowCount, 0);
});

async function signUpAgain(phone: string): Promise<string> {
  await db.query('DELETE FROM otp_codes');
  return signUp(phone);
}
