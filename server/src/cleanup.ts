import type { Db } from './db.ts';

/** What the privacy page promises to keep for 30 days only. */
export async function cleanup(db: Db): Promise<void> {
  await db.query(`DELETE FROM profile_views WHERE viewed_at < now() - interval '30 days'`);
  await db.query(`DELETE FROM name_requests WHERE status = 'pending' AND created_at < now() - interval '30 days'`);
}
