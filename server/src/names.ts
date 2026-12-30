/** Cleans a name for storage and display. Returns null when nothing readable is left. */
export function cleanName(input: string, max = 60): string | null {
  // Control and invisible formatting characters could disguise a name or reverse its text.
  const name = input.normalize('NFC').replace(/[\p{Cc}\p{Cf}\p{Zl}\p{Zp}]/gu, ' ').replace(/\s+/g, ' ').trim();
  return /[\p{L}\p{N}]/u.test(name) ? [...name].slice(0, max).join('').trim() : null;
}

/** Spelling variants of the same Arabic name share one key: أحمد and احمد, منى and مني. */
export const nameKey = (name: string): string =>
  name.normalize('NFKD').replace(/\p{M}|ـ/gu, '').replace(/[ٱأإآ]/g, 'ا').replace(/ى/g, 'ي').replace(/ة/g, 'ه').toLowerCase();

export interface NameGroup { name: string; count: number }

export function groupNames(names: string[]): NameGroup[] {
  const groups = new Map<string, Map<string, number>>();
  for (const name of names) {
    const spellings = groups.get(nameKey(name)) ?? new Map<string, number>();
    spellings.set(name, (spellings.get(name) ?? 0) + 1);
    groups.set(nameKey(name), spellings);
  }
  return [...groups.values()]
    .map((spellings) => {
      const ranked = [...spellings].sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0], 'ar'));
      return { name: ranked[0]![0], count: ranked.reduce((sum, [, n]) => sum + n, 0) };
    })
    .sort((a, b) => b.count - a.count || a.name.localeCompare(b.name, 'ar'));
}
