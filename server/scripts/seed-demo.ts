/** Fills an empty development database with invented people, to see the dashboard working. */
import { randomInt } from 'node:crypto';
import { loadConfig } from '../src/config.ts';
import { keyedHash } from '../src/crypto.ts';
import { createPool, migrate, transaction } from '../src/db.ts';

const config = loadConfig();
if (config.production) throw new Error('البيانات التجريبية ممنوعة في production.');
const db = createPool(config.databaseUrl);
await migrate(db);
if ((await db.query('SELECT 1 FROM users LIMIT 1')).rowCount) throw new Error('القاعدة فيها مستخدمين بالفعل، فمش هنضيف بيانات تجريبية عليهم.');

const pick = <T>(list: readonly T[]): T => list[randomInt(list.length)]!;
const FIRST = ['أحمد', 'محمد', 'منى', 'سارة', 'كريم', 'يوسف', 'نورهان', 'هالة', 'مصطفى', 'ياسمين', 'عمر', 'دينا', 'خالد', 'مريم'];
const LAST = ['السيد', 'فتحي', 'محمود', 'عادل', 'حسن', 'إبراهيم', 'علي', 'صلاح', 'رمضان', 'سمير'];
const SHOPS = ['صيدلية النور', 'معرض الأمل للأثاث', 'مطعم البركة', 'ورشة السلام', 'مكتبة المعرفة'];
const PREFIX: Record<string, string> = { EG: '+2010000', SA: '+9665000', AE: '+9715000', KW: '+965900', JO: '+9627900', MA: '+2126000' };
const COUNTRIES = [...Array(15).fill('EG'), 'SA', 'SA', 'AE', 'KW', 'JO', 'MA'] as string[];

await transaction(db, async (tx) => {
  const ids: string[] = [];
  for (let i = 0; i < 640; i++) {
    const country = pick(COUNTRIES);
    const phone = PREFIX[country]! + String(10000 + i);
    const shop = i % 60 === 0;
    const created = Math.min(randomInt(30), randomInt(30));
    const { rows } = await tx.query<{ id: string }>(
      `INSERT INTO users (phone, phone_hash, country, display_name, plan, created_at, last_seen_at)
       VALUES ($1, $2, $3, $4, $5, now() - $6 * interval '1 day' - $7 * interval '1 minute', now() - $8 * interval '1 minute') RETURNING id`,
      [phone, keyedHash(config.phonePepper, 'phone', phone), country, shop ? pick(SHOPS) : i % 23 === 0 ? null : `${pick(FIRST)} ${pick(LAST)}`,
        shop ? 'business' : i % 19 === 0 ? 'paid' : 'free', created, randomInt(600), Math.min(created * 1440, randomInt(4000))],
    );
    ids.push(rows[0]!.id);
  }
  await tx.query(`UPDATE users SET status = 'suspended' WHERE id = ANY($1)`, [[ids[7], ids[99]]]);
  const cases = [['scam', 58], ['impersonation', 31], ['ads', 17], ['spam', 12], ['threat', 3], ['scam', 24], ['spam', 6]] as const;
  for (const [n, [reason, size]] of cases.entries()) {
    const phone = `+2011000${String(56780 + n)}`;
    await tx.query('INSERT INTO report_cases (phone, created_at) VALUES ($1, now() - $2 * interval \'5 hours\')', [phone, n + 1]);
    for (let r = 0; r < size; r++) {
      await tx.query(`INSERT INTO reports (phone, reporter_id, reason, new_account, created_at) VALUES ($1, $2, $3, $4, now() - $5 * interval '1 minute')`,
        [phone, ids[n * 60 + r], r % 6 === 5 ? 'spam' : reason, n === 3 || r % 9 === 0, randomInt((n + 1) * 300)]);
    }
  }
});
await db.end();
console.log('اتضاف 640 مستخدم وهمي و7 أرقام عليها بلاغات.');
