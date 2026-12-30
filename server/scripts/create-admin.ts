import { randomBytes } from 'node:crypto';
import { loadConfig } from '../src/config.ts';
import { hashPassword } from '../src/crypto.ts';
import { createPool, migrate } from '../src/db.ts';

const email = process.argv[2]?.trim().toLowerCase();
if (!email?.includes('@')) {
  console.error('الاستخدام: npm run admin:create -- you@example.com');
  process.exit(1);
}
const password = process.env.ADMIN_PASSWORD || randomBytes(15).toString('base64url');
if (password.length < 12) throw new Error('ADMIN_PASSWORD لازم يكون 12 حرف على الأقل.');
const db = createPool(loadConfig().databaseUrl);
await migrate(db);
const { rows } = await db.query<{ id: string }>(
  'INSERT INTO admins (email, password_hash) VALUES ($1, $2) ON CONFLICT (email) DO UPDATE SET password_hash = excluded.password_hash RETURNING id',
  [email, await hashPassword(password)],
);
await db.query('DELETE FROM admin_sessions WHERE admin_id = $1', [rows[0]!.id]);
await db.end();
console.log(`الحساب جاهز: ${email}`);
if (!process.env.ADMIN_PASSWORD) console.log(`كلمة السر (مش هتظهر تاني): ${password}`);
