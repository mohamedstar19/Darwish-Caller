import { useEffect, useState } from 'react';
import { api, useApi } from './api.ts';
import { ACCOUNTS, ago, count, country, date } from './format.ts';
import { Failure, Filters, Header, Pager, Search } from './ui.tsx';

interface User { id: string; name: string | null; phone: string; country: string; plan: string; status: string; createdAt: string; lastSeenAt: string; card: { job: string | null; company: string | null; photo: boolean; version: number } | null }
const FILTERS = { all: 'الكل', paid: 'مشتركين', business: 'أنشطة موثقة', card: 'بيظهروا بصورة أو شغل', suspended: 'موقوفين' };
const PLANS = { free: 'مجاني', paid: 'مشترك', business: 'نشاط موثق' };

export function Users() {
  const [text, setText] = useState('');
  const [query, setQuery] = useState({ q: '', filter: 'all' as keyof typeof FILTERS, page: 1 });
  const [busy, setBusy] = useState<string>();
  const { data, error, setError, reload } = useApi<{ total: number; pageSize: number; users: User[] }>(
    `/users?${new URLSearchParams({ q: query.q, filter: query.filter, page: String(query.page) })}`,
  );
  useEffect(() => {
    const timer = setTimeout(() => setQuery((old) => (old.q === text.trim() ? old : { ...old, q: text.trim(), page: 1 })), 300);
    return () => clearTimeout(timer);
  }, [text]);

  const act = async (user: User, path: string, options: { method: string; body?: object }) => {
    setBusy(user.id);
    try {
      await api(`/users/${user.id}${path}`, options);
      reload();
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(undefined);
    }
  };
  const change = (user: User, body: { status?: string; plan?: string }) => act(user, '', { method: 'PATCH', body });

  return (
    <>
      <Header title="المستخدمين">الأرقام مخفية جزئيًا، والأسماء اللي على موبايلات الناس مش بتظهر هنا.</Header>
      <div className="tools">
        <label className="search"><Search /><span className="hidden">بحث</span><input type="search" value={text} onChange={(e) => setText(e.target.value)} placeholder="اسم، أو آخر 4 أرقام من الموبايل" maxLength={60} /></label>
        <Filters options={FILTERS} value={query.filter} onChange={(filter) => setQuery({ ...query, filter, page: 1 })} />
      </div>
      <Failure message={error} retry={() => { setError(undefined); reload(); }} />
      {data && (
        <>
          <div className="panel table">
            <table>
              <thead><tr><th scope="col">الاسم</th><th scope="col">الموبايل</th><th scope="col">البلد</th><th scope="col">سجّل يوم</th><th scope="col">آخر استخدام</th><th scope="col">النوع</th><th scope="col">الحالة</th><th scope="col"><span className="hidden">إجراء</span></th></tr></thead>
              <tbody>
                {data.users.map((u) => (
                  <tr key={u.id}>
                    <th scope="row">
                      <div className="who">
                        {u.card?.photo && <a href={`/admin/api/users/${u.id}/photo?v=${u.card.version}`} target="_blank" rel="noreferrer"><img src={`/admin/api/users/${u.id}/photo?v=${u.card.version}`} alt={`صورة ${u.name ?? u.phone}`} width={44} height={44} /></a>}
                        <div>
                          {u.name ?? <span className="muted">لسه ما كتبش اسمه</span>}
                          {u.card && <small>{[u.card.job, u.card.company].filter(Boolean).join('، ')}</small>}
                        </div>
                      </div>
                    </th>
                    <td><span dir="ltr">{u.phone}</span></td>
                    <td>{country(u.country)}</td>
                    <td>{date(u.createdAt)}</td>
                    <td>{ago(u.lastSeenAt)}</td>
                    <td>
                      <select aria-label={`نوع حساب ${u.name ?? u.phone}`} value={u.plan} disabled={busy === u.id} onChange={(e) => change(u, { plan: e.target.value })}>
                        {Object.entries(PLANS).map(([key, label]) => <option key={key} value={key}>{label}</option>)}
                      </select>
                    </td>
                    <td><span className={`tag ${u.status}`}>{u.status === 'active' ? 'شغال' : 'موقوف'}</span></td>
                    <td className="end">
                      {u.status === 'active'
                        ? <button className="danger" disabled={busy === u.id} onClick={() => change(u, { status: 'suspended' })}>وقّفه</button>
                        : <button disabled={busy === u.id} onClick={() => change(u, { status: 'active' })}>رجّعه</button>}
                      {u.card && <button disabled={busy === u.id} onClick={() => act(u, '/call-card', { method: 'DELETE' })} aria-label={`امسح صورة وشغل ${u.name ?? u.phone}`}>امسح الصورة والشغل</button>}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
            {!data.users.length && <p className="empty">{query.q || query.filter !== 'all' ? 'مفيش مستخدم بالبحث ده.' : 'لسه محدش سجّل. أول ما حد يدخل التطبيق هيظهر هنا.'}</p>}
          </div>
          <div className="foot"><span>{data.total > 0 && count(data.total, ACCOUNTS)}</span><Pager page={query.page} total={data.total} size={data.pageSize} onChange={(page) => setQuery({ ...query, page })} /></div>
        </>
      )}
    </>
  );
}
