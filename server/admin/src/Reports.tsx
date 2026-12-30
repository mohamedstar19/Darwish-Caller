import { useState } from 'react';
import { api, useApi } from './api.ts';
import { ago, num } from './format.ts';
import { Failure, Filters, Header, Pager } from './ui.tsx';

interface Case { phone: string; status: 'open' | 'scam' | 'rejected'; firstAt: string; reporters: number; newAccounts: number; reasons: { reason: string; count: number }[] }
const FILTERS = { open: 'مستنية قرار', scam: 'اتعلّمت نصب', rejected: 'اترفضت', all: 'الكل' };
const REASONS: Record<string, string> = { scam: 'نصب', spam: 'إزعاج', ads: 'إعلانات', threat: 'تهديد', impersonation: 'انتحال صفة' };

/** Many brand-new accounts reporting one number can be a grudge rather than a real warning. */
const suspicious = (c: Case) => c.reporters >= 3 && c.newAccounts / c.reporters >= 0.5;

export function Reports() {
  const [query, setQuery] = useState({ filter: 'open' as keyof typeof FILTERS, page: 1 });
  const [busy, setBusy] = useState<string>();
  /** Decided rows stay in place, so an undo is one click away and the list does not jump. */
  const [decided, setDecided] = useState<Record<string, Case['status']>>({});
  const { data, error, setError, reload } = useApi<{ total: number; pageSize: number; open: number; reports: Case[] }>(`/reports?filter=${query.filter}&page=${query.page}`);

  const go = (next: typeof query) => { setDecided({}); setQuery(next); if (next.filter === query.filter && next.page === query.page) reload(); };
  const decide = async (phone: string, status: Case['status']) => {
    setBusy(phone);
    try {
      await api(`/reports/${encodeURIComponent(phone)}`, { method: 'PUT', body: { status } });
      setDecided((old) => ({ ...old, [phone]: status }));
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(undefined);
    }
  };

  return (
    <>
      <Header title="البلاغات">الرقم مش بيظهر للناس إنه نصب غير بعد ما توافق إنت.</Header>
      <div className="tools"><Filters options={FILTERS} value={query.filter} onChange={(filter) => go({ filter, page: 1 })} /></div>
      <Failure message={error} retry={() => { setError(undefined); reload(); }} />
      {data && (
        <>
          <div className="panel table">
            <table>
              <thead><tr><th scope="col">الرقم</th><th scope="col">السبب</th><th scope="col">عدد المبلغين</th><th scope="col">أول بلاغ</th><th scope="col">القرار</th></tr></thead>
              <tbody>
                {data.reports.map((c) => {
                  const status = decided[c.phone] ?? c.status;
                  return (
                    <tr key={c.phone}>
                      <th scope="row"><span dir="ltr">{c.phone}</span></th>
                      <td className="wrap">
                        {c.reasons.map((r) => `${REASONS[r.reason]} (${num(r.count)})`).join('، ')}
                        {suspicious(c) && <small>{num(c.newAccounts)} من المبلغين حساباتهم جديدة، ممكن تكون كيدية</small>}
                      </td>
                      <td><b>{num(c.reporters)}</b></td>
                      <td>{ago(c.firstAt)}</td>
                      <td>
                        <div className="decision">
                          {status === 'open' ? (
                            <>
                              <button className="solid-danger" disabled={busy === c.phone} onClick={() => decide(c.phone, 'scam')}>علّمه نصب</button>
                              <button disabled={busy === c.phone} onClick={() => decide(c.phone, 'rejected')}>ارفض البلاغ</button>
                            </>
                          ) : (
                            <>
                              <b className={status}>{status === 'scam' ? 'اتعلّم نصب' : 'البلاغ اترفض'}</b>
                              <button className="link" disabled={busy === c.phone} onClick={() => decide(c.phone, 'open')}>تراجع</button>
                            </>
                          )}
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
            {!data.reports.length && <p className="empty">{query.filter === 'open' ? 'مفيش بلاغات مستنية. كله متراجع.' : 'مفيش بلاغات هنا.'}</p>}
          </div>
          <div className="foot"><span /><Pager page={query.page} total={data.total} size={data.pageSize} onChange={(page) => go({ ...query, page })} /></div>
        </>
      )}
    </>
  );
}
