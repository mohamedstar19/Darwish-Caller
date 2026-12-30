import { parsePhoneNumberFromString, type CountryCode } from 'libphonenumber-js/max';

/** Countries that may register. A closed list also limits abuse of the code service. */
export const COUNTRIES = [
  'EG', 'SA', 'AE', 'KW', 'QA', 'BH', 'OM', 'JO', 'LB', 'IQ', 'PS', 'SY', 'YE', 'LY', 'TN', 'DZ', 'MA', 'SD', 'MR', 'SO', 'DJ', 'KM',
] as const;

export interface Phone { e164: string; country: string }

export function parsePhone(input: string, defaultCountry = 'EG'): Phone | null {
  const parsed = parsePhoneNumberFromString(input, defaultCountry as CountryCode);
  if (!parsed?.isValid()) return null;
  return { e164: parsed.number, country: parsed.country ?? 'ZZ' };
}

export const canRegister = (phone: Phone): boolean => (COUNTRIES as readonly string[]).includes(phone.country);

/** +201001239876 becomes "+20 100 ••• 9876". */
export function maskPhone(e164: string): string {
  const parsed = parsePhoneNumberFromString(e164);
  const national = parsed ? String(parsed.nationalNumber) : e164.replace(/^\+/, '');
  const head = national.slice(0, Math.max(0, Math.min(3, national.length - 6)));
  return [parsed ? `+${parsed.countryCallingCode}` : '', head, '•••', national.slice(-4)].filter(Boolean).join(' ');
}
