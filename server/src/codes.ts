import type { Config } from './config.ts';
import { ApiError } from './errors.ts';

/** A service that makes the login code itself, delivers it, and checks what the user typed. */
export interface CodeService {
  /** Returns the service's own id for this code. */
  send(phone: string): Promise<string>;
  check(id: string, code: string): Promise<boolean>;
}

const unavailable = () => new ApiError(503, 'otp_unavailable', 'مش عارفين نبعت الكود دلوقتي. جرّب تاني بعد شوية.');

/** Darwish WhatsApp OTP: `POST /v1/otp/send` and `POST /v1/otp/verify`. */
export function whatsappCodes(url: string, apiKey: string): CodeService {
  const post = async (path: string, body: object): Promise<{ status: number; data: any }> => {
    try {
      const res = await fetch(new URL(path, url), {
        method: 'POST',
        headers: { authorization: `Bearer ${apiKey}`, 'content-type': 'application/json' },
        body: JSON.stringify(body),
        signal: AbortSignal.timeout(10_000),
      });
      return { status: res.status, data: await res.json() };
    } catch {
      throw unavailable();
    }
  };
  // The service's own reason (expired subscription, wrong key...) is for the server log, not for the person signing in.
  const refuse = (status: number, data: any): never => {
    console.error(`WhatsApp OTP refused: ${status} ${data?.error?.code ?? data?.code ?? data?.error ?? ''}`);
    throw unavailable();
  };
  return {
    async send(phone) {
      const { status, data } = await post('/v1/otp/send', { phone, template: 'login', lang: 'ar' });
      if (status === 429) throw new ApiError(429, 'otp_wait', 'استنى شوية قبل ما تطلب كود تاني.');
      if (status !== 200 || typeof data?.request_id !== 'string') return refuse(status, data);
      return data.request_id;
    },
    async check(id, code) {
      const { status, data } = await post('/v1/otp/verify', { request_id: id, code });
      if (status === 404) return false;
      if (status !== 200) return refuse(status, data);
      return data.valid === true;
    },
  };
}

/** Null means test mode: the server makes the code and returns it in the response. */
export function createCodes(config: Config): CodeService | null {
  return config.otpProvider === 'whatsapp' ? whatsappCodes(config.otpUrl, config.otpApiKey) : null;
}
