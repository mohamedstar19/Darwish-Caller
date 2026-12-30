import type { ReactNode } from 'react';
import { num } from './format.ts';

const icon = (path: ReactNode) => () => (
  <svg aria-hidden="true" width="21" height="21" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">{path}</svg>
);
export const Dashboard = icon(<><rect x="4" y="4" width="7" height="9" rx="1.5" /><rect x="13" y="4" width="7" height="5" rx="1.5" /><rect x="13" y="11" width="7" height="9" rx="1.5" /><rect x="4" y="15" width="7" height="5" rx="1.5" /></>);
export const Users = icon(<><circle cx="9" cy="8" r="3.5" /><path d="M3 20c0-3.5 2.7-6 6-6s6 2.5 6 6M16 5a3.5 3.5 0 0 1 0 6.5M18 14.5c1.9.9 3 2.9 3 5.5" /></>);
export const Warning = icon(<path d="M12 4l9 16H3zM12 10v4M12 17v.1" />);
export const Search = icon(<><circle cx="11" cy="11" r="6.5" /><path d="M16 16l4.5 4.5" /></>);

export const Header = ({ title, children }: { title: string; children?: ReactNode }) => (
  <header><h1>{title}</h1><p>{children}</p></header>
);

export const Failure = ({ message, retry }: { message?: string; retry: () => void }) =>
  message ? <div className="failure" role="alert"><span>{message}</span><button onClick={retry}>جرّب تاني</button></div> : null;

export function Filters<K extends string>({ options, value, onChange }: { options: Record<K, string>; value: K; onChange: (key: K) => void }) {
  return (Object.keys(options) as K[]).map((key) => (
    <button key={key} className="filter" aria-pressed={key === value} onClick={() => onChange(key)}>{options[key]}</button>
  ));
}

export function Pager({ page, total, size, onChange }: { page: number; total: number; size: number; onChange: (page: number) => void }) {
  const pages = Math.max(1, Math.ceil(total / size));
  if (pages === 1) return null;
  return (
    <div className="pager">
      <button disabled={page <= 1} onClick={() => onChange(page - 1)}>السابق</button>
      <span>صفحة {num(page)} من {num(pages)}</span>
      <button disabled={page >= pages} onClick={() => onChange(page + 1)}>التالي</button>
    </div>
  );
}
