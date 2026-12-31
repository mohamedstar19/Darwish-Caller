import assert from 'node:assert/strict';
import { existsSync, readFileSync } from 'node:fs';
import { test } from 'node:test';
import { world } from './helpers.ts';

const built = existsSync(new URL('../site/dist/index.html', import.meta.url));

test('the public pages open, and leave the API and dashboard alone', { skip: !built && 'run npm run build first' }, async () => {
  const { app, call } = await world();
  for (const url of ['/', '/privacy', '/remove']) {
    const res = await app.inject(url);
    assert.equal(res.statusCode, 200, url);
    assert.match(String(res.headers['content-type']), /text\/html/);
    assert.doesNotMatch(res.body, /%[A-Z_]+%/, 'every placeholder is filled in');
    assert.doesNotMatch(res.body, /<script>|<style|style="/, 'the content policy blocks inline code and styles');
  }
  assert.equal((await call('GET', '/health')).body.ok, true);
  assert.equal((await call('GET', '/v1/me')).status, 401);
  assert.equal((await app.inject('/nothing-here')).statusCode, 404);
});

test('the download button offers the version the Android build makes', { skip: !built && 'run npm run build first' }, () => {
  const page = readFileSync(new URL('../site/dist/index.html', import.meta.url), 'utf8');
  const offered = page.match(/href="\/download\/meen-([\d.]+)\.apk"/)?.[1];
  const gradle = readFileSync(new URL('../../android/app/build.gradle.kts', import.meta.url), 'utf8');
  if (offered) assert.equal(offered, gradle.match(/versionName = "(.+)"/)?.[1]);
});
