import assert from 'node:assert/strict';
import { test } from 'node:test';
import { cleanup } from '../src/cleanup.ts';
import { world } from './helpers.ts';

const { call, db, signUp } = await world();
const SARA = '+201001230001', OMAR = '+201001230002', HIDDEN = '+201001230003', NOBODY = '+201001230009';
const sara = await signUp(SARA, 'سارة'), omar = await signUp(OMAR, 'عمر'), hidden = await signUp(HIDDEN, 'ليلى');
const look = async (token: string, phone: string, context = 'search') => (await call('GET', `/v1/lookup?phone=${encodeURIComponent(phone)}&context=${context}`, { token })).body;
const views = async (token: string) => (await call('GET', '/v1/me/views', { token })).body.views.map((v: { name: string }) => v.name);
const show = (token: string, enabled: boolean) => call('PUT', '/v1/me/views', { token, body: { enabled, ...(enabled && { consentVersion: 'v1' }) } });
const requests = async (token: string) => (await call('GET', '/v1/requests', { token })).body.requests;
const ask = (token: string, phone: string) => call('POST', '/v1/requests', { token, body: { phone } });
const answer = (token: string, id: string, accept: boolean) => call('PUT', `/v1/requests/${id}`, { token, body: { accept } });
const stored = async () => (await db.query('SELECT 1 FROM profile_views')).rowCount;

test('views are recorded only when both people chose to show them', async () => {
  assert.equal((await call('GET', '/v1/me', { token: sara })).body.showViews, false, 'hidden is the default');
  await look(sara, OMAR);
  await show(omar, true);
  await look(sara, OMAR);
  assert.equal(await stored(), 0, 'nothing is kept about someone who hides');
  assert.equal((await call('PUT', '/v1/me/views', { token: sara, body: { enabled: true } })).body.code, 'consent_missing');
  await show(sara, true);
  await look(sara, HIDDEN);
  await look(sara, SARA);
  await look(sara, OMAR, 'call');
  assert.equal(await stored(), 0, 'not for hidden people, oneself, or calls');
  await look(sara, OMAR);
  await look(sara, OMAR);
  const { body } = await call('GET', '/v1/me/views', { token: omar });
  assert.equal(body.views.length, 1, 'once per person');
  assert.deepEqual(Object.keys(body.views[0]).sort(), ['name', 'viewedAt'], 'never the number');
  assert.equal(body.views[0].name, 'سارة');
  assert.equal((await call('GET', '/v1/me/export', { token: sara })).body.viewedNumbers[0].phone, OMAR);
});

test('hiding again wipes what was recorded, and old views go by themselves', async () => {
  await show(sara, false);
  assert.deepEqual(await views(omar), []);
  assert.equal(await stored(), 0);
  await show(sara, true);
  await look(sara, OMAR);
  await db.query(`UPDATE profile_views SET viewed_at = now() - interval '31 days'`);
  assert.deepEqual(await views(omar), []);
  await cleanup(db);
  assert.equal(await stored(), 0);
});

test('a request shows the name only after a yes, and can be taken back', async () => {
  await call('PATCH', '/v1/me', { token: hidden, body: { searchable: false, showNameOnCall: false } });
  await call('PUT', '/v1/me/call-card', { token: hidden, body: { job: 'سر' } });
  assert.equal((await look(sara, HIDDEN)).kind, 'unknown');
  assert.equal((await ask(sara, HIDDEN)).status, 204);
  await ask(sara, HIDDEN);
  assert.equal((await look(sara, HIDDEN)).kind, 'unknown', 'asking alone shows nothing');
  assert.equal((await call('GET', '/v1/me', { token: hidden })).body.waitingRequests, 1);
  const [request] = await requests(hidden);
  assert.deepEqual([request.name, request.phone, request.accepted], ['سارة', SARA, false]);
  assert.equal((await answer(omar, request.id, true)).status, 404, 'only the person asked can answer');

  await answer(hidden, request.id, true);
  assert.equal((await look(sara, HIDDEN)).name, 'ليلى');
  assert.deepEqual(await look(sara, HIDDEN, 'call'), { kind: 'person', name: 'ليلى', reason: null, scam: null, card: null }, 'the name, and not the card');
  assert.equal((await look(omar, HIDDEN)).kind, 'unknown', 'nobody else');
  assert.equal((await call('GET', '/v1/me', { token: hidden })).body.waitingRequests, 0);

  await answer(hidden, request.id, false);
  assert.equal((await look(sara, HIDDEN)).kind, 'unknown');
  await ask(sara, HIDDEN);
  assert.deepEqual(await requests(hidden), [], 'no asking again after a no');
});

test('the person asking cannot tell who has the app or who refused', async () => {
  const refused = await ask(sara, HIDDEN), absent = await ask(sara, NOBODY), fresh = await ask(sara, OMAR);
  assert.deepEqual([refused, absent], [fresh, fresh]);
  assert.deepEqual((await call('GET', '/v1/me/export', { token: sara })).body.acceptedRequests, []);
  assert.equal((await ask(sara, SARA)).status, 400);
  assert.equal((await ask(await signUp('+201001230005'), OMAR)).body.code, 'name_missing');
});

test('requests from scammers are hidden, and old ones expire', async () => {
  assert.equal((await requests(omar)).length, 1);
  await db.query(`INSERT INTO report_cases (phone, status) VALUES ($1, 'scam')`, [SARA]);
  assert.equal((await requests(omar)).length, 0);
  assert.equal((await call('GET', '/v1/me', { token: omar })).body.waitingRequests, 0);
  await db.query('DELETE FROM report_cases');
  await db.query(`UPDATE name_requests SET created_at = now() - interval '31 days'`);
  await cleanup(db);
  assert.equal((await requests(omar)).length, 0);
  assert.equal((await db.query(`SELECT 1 FROM name_requests WHERE status = 'refused'`)).rowCount, 1, 'a refusal is remembered');
});

test('deleting the account removes its views and requests', async () => {
  await look(sara, OMAR);
  await ask(sara, OMAR);
  await call('DELETE', '/v1/me', { token: sara });
  assert.equal(await stored(), 0);
  assert.equal((await db.query('SELECT 1 FROM name_requests')).rowCount, 0);
});
