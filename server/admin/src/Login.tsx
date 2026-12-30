import { useState, type FormEvent } from 'react';
import { api } from './api.ts';

export function Login({ onDone }: { onDone: (email: string) => void }) {
  const [error, setError] = useState<string>();
  const [busy, setBusy] = useState(false);
  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    setBusy(true);
    setError(undefined);
    try {
      onDone((await api<{ email: string }>('/login', { method: 'POST', body: { email: form.get('email'), password: form.get('password') } })).email);
    } catch (e) {
      setError((e as Error).message);
      setBusy(false);
    }
  };
  return (
    <main className="login">
      <form onSubmit={submit}>
        <div className="brand">مين؟</div>
        <h1>لوحة التحكم</h1>
        <label>الإيميل<input name="email" type="email" dir="ltr" autoComplete="username" required autoFocus /></label>
        <label>كلمة السر<input name="password" type="password" dir="ltr" autoComplete="current-password" required /></label>
        {error && <p role="alert">{error}</p>}
        <button className="primary" disabled={busy}>{busy ? 'ثانية واحدة' : 'دخول'}</button>
      </form>
    </main>
  );
}
