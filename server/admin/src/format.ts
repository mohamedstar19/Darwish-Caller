const LOCALE = 'ar-EG-u-nu-latn';
const TIME_ZONE = 'Africa/Cairo';

const numbers = new Intl.NumberFormat('en-US');
const regions = new Intl.DisplayNames('ar', { type: 'region', style: 'short' });
const dates = new Intl.DateTimeFormat(LOCALE, { day: 'numeric', month: 'long', timeZone: TIME_ZONE });
const datesWithYear = new Intl.DateTimeFormat(LOCALE, { day: 'numeric', month: 'long', year: 'numeric', timeZone: TIME_ZONE });

export const num = (n: number) => numbers.format(n);
const COMMON: Record<string, string> = { SA: 'السعودية', AE: 'الإمارات', PS: 'فلسطين', ZZ: 'غير معروف' };
export const country = (code: string) => COMMON[code] ?? regions.of(code) ?? code;

export function date(iso: string): string {
  const value = new Date(iso);
  return (value.getFullYear() === new Date().getFullYear() ? dates : datesWithYear).format(value);
}

export function ago(iso: string): string {
  const minutes = Math.round((Date.now() - new Date(iso).getTime()) / 60_000);
  if (minutes < 6) return 'دلوقتي';
  if (minutes < 60) return `من ${count(minutes, { one: 'دقيقة', two: 'دقيقتين', few: 'دقايق', many: 'دقيقة' })}`;
  if (minutes < 60 * 24) return `من ${count(Math.round(minutes / 60), { one: 'ساعة', two: 'ساعتين', few: 'ساعات', many: 'ساعة' })}`;
  return `من ${count(Math.round(minutes / 1440), { one: 'يوم', two: 'يومين', few: 'أيام', many: 'يوم' })}`;
}

/** Arabic counts: 1, 2, 3 to 10 and 11 or more each take their own form. */
export const ACCOUNTS = { one: 'حساب واحد', two: 'حسابين', few: 'حسابات', many: 'حساب' };
export const PEOPLE = { one: 'مسجل واحد', two: 'مسجلين اتنين', few: 'مسجلين', many: 'مسجل' };
export function count(n: number, forms: { one: string; two: string; few: string; many: string }): string {
  if (n === 1) return forms.one;
  if (n === 2) return forms.two;
  const tail = n % 100;
  return `${num(n)} ${tail >= 3 && tail <= 10 ? forms.few : forms.many}`;
}
