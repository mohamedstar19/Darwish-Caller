import assert from 'node:assert/strict';
import { test } from 'node:test';
import { world } from './helpers.ts';

const { call, signUp } = await world({ rateLimits: true });

test('lookups are capped per user, so the directory cannot be scraped', async () => {
  const a = await signUp('+201001230001');
  const b = await signUp('+201001230002');
  const look = async (token: string) => (await call('GET', '/v1/lookup?phone=01001230002&context=search', { token })).status;
  const statuses = await Promise.all(Array.from({ length: 501 }, () => look(a)));
  assert.equal(statuses.filter((s) => s === 200).length, 500);
  assert.equal(await look(a), 429);
  assert.equal(await look(b), 200, 'one person reaching the cap does not affect another');
});

test('admin password guesses are limited', async () => {
  const statuses: number[] = [];
  for (let i = 0; i < 11; i++) statuses.push((await call('POST', '/admin/api/login', { body: { email: 'a@b.c', password: 'x' } })).status);
  assert.equal(statuses.at(-1), 429);
});
