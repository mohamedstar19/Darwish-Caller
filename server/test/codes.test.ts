import assert from 'node:assert/strict';
import { createServer } from 'node:http';
import type { AddressInfo } from 'node:net';
import { after, test } from 'node:test';
import { whatsappCodes } from '../src/codes.ts';
import { world } from './helpers.ts';

/** Answers like Darwish WhatsApp OTP. */
let answer: (path: string, body: any) => [number, object] = () => [500, {}];
const seen: { path: string; auth?: string; body: any }[] = [];
const service = createServer(async (req, res) => {
  let text = '';
  for await (const chunk of req) text += chunk;
  const body = JSON.parse(text);
  seen.push({ path: req.url!, auth: req.headers.authorization, body });
  const [status, data] = answer(req.url!, body);
  res.writeHead(status, { 'content-type': 'application/json' }).end(JSON.stringify(data));
}).listen(0, '127.0.0.1');
await new Promise((ready) => service.once('listening', ready));
after(() => service.close());

const { call, db } = await world({}, whatsappCodes(`http://127.0.0.1:${(service.address() as AddressInfo).port}`, 'sk_test'));
const start = (phone: string) => call('POST', '/v1/auth/start', { body: { phone } });
const verify = (phone: string, code: string) => call('POST', '/v1/auth/verify', { body: { phone, code } });

test('signs in with a code the WhatsApp service made and checks', async () => {
  answer = (path, body) => path === '/v1/otp/send' ? [200, { request_id: 'otp_1', expires_in: 300 }] : [200, { valid: body.code === '482913' }];
  const sent = await start('01001234567');
  assert.deepEqual(sent.body, { sent: true }, 'the code never comes back in the response');
  assert.deepEqual(seen.at(-1), { path: '/v1/otp/send', auth: 'Bearer sk_test', body: { phone: '+201001234567', template: 'login', lang: 'ar' } });

  assert.equal((await verify('01001234567', '000000')).status, 400);
  const ok = await verify('01001234567', '482913');
  assert.equal(ok.status, 200);
  assert.ok(ok.body.token);
  assert.deepEqual(seen.at(-1)!.body, { request_id: 'otp_1', code: '482913' });
  assert.equal((await verify('01001234567', '482913')).status, 400, 'a code works once');
});

test('a failed send is explained, and does not make the person wait', async () => {
  answer = () => [403, { error: { code: 'subscription_expired' } }];
  const failed = await start('01001234568');
  assert.equal(failed.status, 503);
  assert.equal(failed.body.code, 'otp_unavailable');
  assert.equal((await verify('01001234568', '123456')).status, 400);
  answer = () => [200, { request_id: 'otp_2' }];
  assert.equal((await start('01001234568')).status, 200);
  assert.equal((await start('01001234568')).status, 429, 'a real send does');
});

test('an outage during checking is not reported as a wrong code', async () => {
  await db.query('DELETE FROM otp_codes');
  answer = (path) => path === '/v1/otp/send' ? [200, { request_id: 'otp_3' }] : [500, {}];
  await start('01001234569');
  assert.equal((await verify('01001234569', '123456')).status, 503);
});
