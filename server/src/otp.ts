import { randomInt, timingSafeEqual } from 'node:crypto';
import type { CodeService } from './codes.ts';
import type { Config } from './config.ts';
import { keyedHash } from './crypto.ts';
import type { Db } from './db.ts';
import { ApiError } from './errors.ts';

export type OtpPurpose = 'login' | 'optout';
const DAILY_LIMIT = 5;
const MAX_ATTEMPTS = 5;

export class Otp {
  readonly #db: Db;
  readonly #config: Config;
  readonly #codes: CodeService | null;
  constructor(db: Db, config: Config, codes: CodeService | null) {
    this.#db = db;
    this.#config = config;
    this.#codes = codes;
  }

  #codeHash(phone: string, purpose: OtpPurpose, code: string): Buffer {
    return keyedHash(this.#config.phonePepper, `otp-${purpose}`, `${phone}:${code}`);
  }

  /** Sends a code. Returns it only in test mode. */
  async send(phone: string, phoneHash: Buffer, purpose: OtpPurpose): Promise<string | undefined> {
    const code = String(randomInt(1_000_000)).padStart(6, '0');
    // One statement, so parallel requests cannot slip past the cooldown or the daily limit.
    const { rowCount } = await this.#db.query(
      `INSERT INTO otp_codes AS o (phone_hash, purpose, code_hash, expires_at)
       VALUES ($1, $2, $3, now() + interval '5 minutes')
       ON CONFLICT (phone_hash, purpose) DO UPDATE SET
         code_hash = excluded.code_hash, expires_at = excluded.expires_at, remote_id = NULL, attempts = 0, last_sent_at = now(),
         sent_count = CASE WHEN o.window_start < now() - interval '1 day' THEN 1 ELSE o.sent_count + 1 END,
         window_start = CASE WHEN o.window_start < now() - interval '1 day' THEN now() ELSE o.window_start END
       WHERE o.last_sent_at < now() - interval '60 seconds'
         AND (o.sent_count < $4 OR o.window_start < now() - interval '1 day')`,
      [phoneHash, purpose, this.#codeHash(phone, purpose, code), DAILY_LIMIT],
    );
    if (!rowCount) throw new ApiError(429, 'otp_wait', 'استنى شوية قبل ما تطلب كود تاني.');
    if (!this.#codes) return code;
    try {
      const id = await this.#codes.send(phone);
      await this.#db.query('UPDATE otp_codes SET remote_id = $3 WHERE phone_hash = $1 AND purpose = $2', [phoneHash, purpose, id]);
    } catch (error) {
      // Nothing was sent, so it does not count and the person may try again at once.
      await this.#db.query(
        `UPDATE otp_codes SET last_sent_at = now() - interval '61 seconds', sent_count = sent_count - 1 WHERE phone_hash = $1 AND purpose = $2`,
        [phoneHash, purpose],
      );
      throw error;
    }
  }

  async verify(phone: string, phoneHash: Buffer, purpose: OtpPurpose, code: string): Promise<void> {
    // The attempt is counted before the code is compared, so guesses sent in parallel all count.
    const { rows } = await this.#db.query<{ code_hash: Buffer; remote_id: string | null }>(
      `UPDATE otp_codes SET attempts = attempts + 1
       WHERE phone_hash = $1 AND purpose = $2 AND expires_at > now() AND attempts < $3
       RETURNING code_hash, remote_id`,
      [phoneHash, purpose, MAX_ATTEMPTS],
    );
    const stored = rows[0]?.code_hash;
    const remote = rows[0]?.remote_id;
    const right = this.#codes
      ? !!remote && await this.#codes.check(remote, code)
      : !!stored && timingSafeEqual(stored, this.#codeHash(phone, purpose, code));
    if (!right) throw new ApiError(400, 'otp_wrong', 'الكود غلط أو وقته خلص.');
    const used = await this.#db.query(
      `UPDATE otp_codes SET expires_at = now() WHERE phone_hash = $1 AND purpose = $2 AND code_hash = $3 AND expires_at > now()`,
      [phoneHash, purpose, stored],
    );
    if (!used.rowCount) throw new ApiError(400, 'otp_wrong', 'الكود غلط أو وقته خلص.');
  }
}
