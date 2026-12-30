import { useState } from 'react';
import { useApi } from './api.ts';
import { ago, count, country, date, num, PEOPLE } from './format.ts';
import { Failure, Header } from './ui.tsx';

interface Data {
  users: number; newToday: number; activeToday: number; subscribers: number; businesses: number; suspended: number;
  openReports: number; oldestReport: string | null;
  days: { day: string; count: number }[]; countries: { country: string; count: number }[];
}

const percent = (part: number, whole: number) => (whole ? `${Math.round((part / whole) * 100)}%` : '0%');

export function Overview() {
  const { data, error, reload } = useApi<Data>('/overview');
  return (
    <>
      <Header title="نظرة عامة">كل اللي حصل على التطبيق لحد دلوقتي.</Header>
      <Failure message={error} retry={reload} />
      {data && (
        <>
          <div className="stats">
            <Stat label="كل المسجلين" value={data.users} note={`+${num(data.newToday)} النهارده`} />
            <Stat label="استخدموه النهارده" value={data.activeToday} note={`${percent(data.activeToday, data.users)} من المسجلين`} />
            <Stat label="أرقام مستنية مراجعة" value={data.openReports} note={data.oldestReport ? `أول بلاغ ${ago(data.oldestReport)}` : 'مفيش حاجة متأخرة'} />
            <Stat label="اشتراكات شغالة" value={data.subscribers} note={`منهم ${num(data.businesses)} نشاط موثق`} />
          </div>
          <div className="row">
            <Signups days={data.days} />
            <Countries rows={data.countries} total={data.users} />
          </div>
          <section className="panel todo">
            <h2>محتاج منك قرار</h2>
            {data.openReports > 0 && <a href="#/reports"><span>أرقام عليها بلاغات مستنية مراجعة: {num(data.openReports)}</span><b>راجعهم</b></a>}
            {data.suspended > 0 && <a href="#/users"><span>حسابات موقوفة: {num(data.suspended)}</span><b>شوف المستخدمين</b></a>}
            {!data.openReports && !data.suspended && <p>مفيش حاجة مستنياك دلوقتي.</p>}
          </section>
        </>
      )}
    </>
  );
}

const Stat = ({ label, value, note }: { label: string; value: number; note: string }) => (
  <div className="panel stat"><div>{label}</div><strong>{num(value)}</strong><small>{note}</small></div>
);

function Signups({ days }: { days: Data['days'] }) {
  const [picked, setPicked] = useState(days.length - 1);
  const top = Math.max(1, ...days.map((d) => d.count));
  const label = (d: Data['days'][number]) => `${date(`${d.day}T12:00:00Z`)}: ${d.count ? count(d.count, PEOPLE) : 'مفيش مسجلين'}`;
  return (
    <section className="panel chart">
      <div className="chart-head"><h2>مسجلين جداد كل يوم</h2><output>{days[picked] && label(days[picked])}</output></div>
      <div className="bars">
        {days.map((d, i) => (
          <button key={d.day} aria-label={label(d)} aria-pressed={i === picked} onMouseEnter={() => setPicked(i)} onFocus={() => setPicked(i)} onClick={() => setPicked(i)}>
            <span style={{ height: `${(d.count / top) * 100}%` }} />
          </button>
        ))}
      </div>
      <div className="axis" aria-hidden="true">{days.map((d) => <span key={d.day}>{Number(d.day.slice(8))}</span>)}</div>
    </section>
  );
}

function Countries({ rows, total }: { rows: Data['countries']; total: number }) {
  const top = rows.length > 5 ? rows.slice(0, 4) : rows;
  const rest = rows.slice(top.length).reduce((sum, r) => sum + r.count, 0);
  return (
    <section className="panel countries">
      <h2>المسجلين حسب البلد</h2>
      <table>
        <thead><tr><th scope="col">البلد</th><th scope="col">العدد</th><th scope="col">النسبة</th></tr></thead>
        <tbody>
          {top.map((r) => <tr key={r.country}><th scope="row">{country(r.country)}</th><td>{num(r.count)}</td><td>{percent(r.count, total)}</td></tr>)}
          {rest > 0 && <tr><th scope="row">باقي الدول</th><td>{num(rest)}</td><td>{percent(rest, total)}</td></tr>}
        </tbody>
      </table>
    </section>
  );
}
