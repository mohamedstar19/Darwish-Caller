import { randomBytes } from 'node:crypto';
import { existsSync, readFileSync, writeFileSync } from 'node:fs';

if (existsSync('.env')) {
  console.log('.env موجود، ومش هنغيّره: المفاتيح اللي فيه لازمة لقراءة البيانات المحفوظة.');
} else {
  const text = readFileSync('.env.example', 'utf8')
    .replace(/^PHONE_PEPPER=$/m, `PHONE_PEPPER=${randomBytes(32).toString('base64url')}`)
    .replace(/^NAMES_KEY=$/m, `NAMES_KEY=${randomBytes(32).toString('base64')}`);
  writeFileSync('.env', text, { mode: 0o600 });
  console.log('اتعمل ملف .env بمفاتيح جديدة. احفظ نسخة منه في مكان آمن.');
}
