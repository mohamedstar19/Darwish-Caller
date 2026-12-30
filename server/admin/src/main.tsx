import '@fontsource/alexandria/700.css';
import '@fontsource/alexandria/800.css';
import '@fontsource/ibm-plex-sans-arabic/400.css';
import '@fontsource/ibm-plex-sans-arabic/500.css';
import '@fontsource/ibm-plex-sans-arabic/600.css';
import './style.css';
import { useEffect, useState } from 'react';
import { createRoot } from 'react-dom/client';
import { api, RequestError } from './api.ts';
import { Login } from './Login.tsx';
import { Overview } from './Overview.tsx';
import { Reports } from './Reports.tsx';
import { Dashboard, Users as UsersIcon, Warning } from './ui.tsx';
import { Users } from './Users.tsx';

const PAGES = {
  '': { title: 'نظرة عامة', icon: Dashboard, view: Overview },
  users: { title: 'المستخدمين', icon: UsersIcon, view: Users },
  reports: { title: 'البلاغات', icon: Warning, view: Reports },
} as const;
type Page = keyof typeof PAGES;

const currentPage = (): Page => {
  const name = window.location.hash.replace(/^#\/?/, '');
  return name in PAGES ? (name as Page) : '';
};

function App() {
  const [email, setEmail] = useState<string | null>();
  const [failed, setFailed] = useState<string>();
  const [page, setPage] = useState(currentPage);

  useEffect(() => {
    api<{ email: string }>('/me').then((me) => setEmail(me.email), (e: Error) => (e instanceof RequestError && e.status === 401 ? setEmail(null) : setFailed(e.message)));
    const signedOut = () => setEmail(null);
    const navigated = () => setPage(currentPage());
    window.addEventListener('signed-out', signedOut);
    window.addEventListener('hashchange', navigated);
    return () => {
      window.removeEventListener('signed-out', signedOut);
      window.removeEventListener('hashchange', navigated);
    };
  }, []);
  useEffect(() => { document.title = `${PAGES[page].title} | مين؟`; }, [page]);

  if (failed) return <main className="alone"><p>{failed}</p><button className="primary" onClick={() => window.location.reload()}>جرّب تاني</button></main>;
  if (email === undefined) return null;
  if (email === null) return <Login onDone={setEmail} />;

  const View = PAGES[page].view;
  return (
    <div className="shell">
      <aside>
        <div className="brand">مين؟</div>
        <nav aria-label="لوحة التحكم">
          {(Object.keys(PAGES) as Page[]).map((key) => {
            const Icon = PAGES[key].icon;
            return <a key={key} href={`#/${key}`} aria-current={key === page ? 'page' : undefined}><Icon />{PAGES[key].title}</a>;
          })}
        </nav>
        <div className="account">
          <span dir="ltr">{email}</span>
          <button onClick={() => api('/logout', { method: 'POST' }).then(() => setEmail(null), () => setEmail(null))}>خروج</button>
        </div>
      </aside>
      <main><View /></main>
    </div>
  );
}

createRoot(document.getElementById('root')!).render(<App />);
