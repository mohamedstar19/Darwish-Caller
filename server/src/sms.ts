export interface SmsSender {
  /** True only for the test sender: the code is then returned to the caller instead of being texted. */
  exposesCode: boolean;
  send(phone: string, text: string): Promise<void>;
}

/** Add the real provider here once it is chosen; nothing else needs to change. */
export function createSms(provider: string): SmsSender {
  if (provider === 'console') return { exposesCode: true, send: async () => {} };
  throw new Error(`Unknown SMS_PROVIDER "${provider}".`);
}
