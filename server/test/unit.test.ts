import assert from 'node:assert/strict';
import { test } from 'node:test';
import { loadConfig } from '../src/config.ts';
import { decrypt, encrypt } from '../src/crypto.ts';
import { cleanName, groupNames } from '../src/names.ts';
import { maskPhone, parsePhone } from '../src/phone.ts';

test('phones: local, international and Arabic digits give one number', () => {
  for (const input of ['01001239876', '+20 100 123 9876', '0020 100 123 9876', '٠١٠٠١٢٣٩٨٧٦']) {
    assert.equal(parsePhone(input)?.e164, '+201001239876', input);
  }
  assert.deepEqual(parsePhone('0501234567', 'SA'), { e164: '+966501234567', country: 'SA' });
  assert.equal(parsePhone('12345'), null);
});

test('masking keeps the middle hidden, short numbers included', () => {
  assert.equal(maskPhone('+201001239876'), '+20 100 ••• 9876');
  assert.equal(maskPhone('+96590001234'), '+965 90 ••• 1234');
});

test('names: spellings merge, the commonest is shown, direction tricks are removed', () => {
  assert.deepEqual(groupNames(['أحمد الشغل', 'احمد الشغل', 'أحمد الشغل', 'حمادة', 'حماده']), [
    { name: 'أحمد الشغل', count: 3 },
    { name: 'حمادة', count: 2 },
  ]);
  assert.equal(cleanName('  أحمد\u202E  \n علي '), 'أحمد علي');
  assert.equal(cleanName(' \u200F ... '), null);
});

test('encryption round-trips and rejects tampering', () => {
  const key = Buffer.alloc(32, 1);
  const data = encrypt(key, 'أحمد');
  assert.equal(decrypt(key, data), 'أحمد');
  data[data.length - 1]! ^= 1;
  assert.throws(() => decrypt(key, data));
});

test('production refuses the sender that reveals codes', () => {
  const env = { DATABASE_URL: 'x', PHONE_PEPPER: 'p'.repeat(40), NAMES_KEY: Buffer.alloc(32).toString('base64') };
  assert.throws(() => loadConfig({ ...env, NODE_ENV: 'production' }), /SMS_PROVIDER/);
  assert.equal(loadConfig(env).production, false);
});
