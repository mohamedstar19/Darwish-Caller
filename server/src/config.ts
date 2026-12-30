export interface Config {
  production: boolean;
  port: number;
  host: string;
  databaseUrl: string;
  phonePepper: string;
  namesKey: Buffer;
  otpProvider: 'test' | 'whatsapp';
  otpUrl: string;
  otpApiKey: string;
  trustProxy: number;
  rateLimits: boolean;
}

export function loadConfig(env: NodeJS.ProcessEnv = process.env): Config {
  const need = (key: string): string => {
    const value = env[key];
    if (!value) throw new Error(`${key} is not set. Run "npm run setup" or see .env.example.`);
    return value;
  };
  const production = env.NODE_ENV === 'production';
  const namesKey = Buffer.from(need('NAMES_KEY'), 'base64');
  if (namesKey.length !== 32) throw new Error('NAMES_KEY must be 32 bytes, base64 encoded.');
  const phonePepper = need('PHONE_PEPPER');
  if (phonePepper.length < 32) throw new Error('PHONE_PEPPER must be at least 32 characters.');
  const otpProvider = env.OTP_PROVIDER ?? 'test';
  if (otpProvider !== 'test' && otpProvider !== 'whatsapp') throw new Error('OTP_PROVIDER must be test or whatsapp.');
  if (production && otpProvider === 'test') {
    throw new Error('OTP_PROVIDER=test returns login codes in the response, so it cannot run in production.');
  }
  return {
    production,
    port: Number(env.PORT ?? 3000),
    host: env.HOST ?? '127.0.0.1',
    databaseUrl: need('DATABASE_URL'),
    phonePepper,
    namesKey,
    otpProvider,
    otpUrl: otpProvider === 'whatsapp' ? need('OTP_URL') : '',
    otpApiKey: otpProvider === 'whatsapp' ? need('OTP_API_KEY') : '',
    trustProxy: Number(env.TRUST_PROXY ?? 0),
    rateLimits: true,
  };
}
