const get = <T extends HTMLElement>(id: string) => document.getElementById(id) as T;
const ask = get<HTMLFormElement>('ask');
const check = get<HTMLFormElement>('confirm');
const done = get('done');
const error = get('error');
const phone = get<HTMLInputElement>('phone');
const country = get<HTMLSelectElement>('country');
const code = get<HTMLInputElement>('code');

const latinDigits = (text: string) => text.replace(/[٠-٩۰-۹]/g, (d) => String(d.charCodeAt(0) & 15));

async function post(path: string, body: object): Promise<any> {
  let res: Response;
  try {
    res = await fetch(path, { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify(body) });
  } catch {
    throw new Error('مش عارفين نوصل للسيرفر. اتأكد من الإنترنت وجرّب تاني.');
  }
  const data = await res.json().catch(() => null);
  if (!res.ok) throw new Error(data?.message ?? 'حصلت مشكلة عندنا. جرّب تاني.');
  return data;
}

function onSubmit(form: HTMLFormElement, send: () => Promise<void>) {
  const button = form.querySelector<HTMLButtonElement>('button')!;
  form.addEventListener('submit', async (event) => {
    event.preventDefault();
    if (button.disabled) return;
    button.disabled = true;
    error.textContent = '';
    try {
      await send();
    } catch (e) {
      error.textContent = (e as Error).message;
    } finally {
      button.disabled = false;
    }
  });
}

// The number the code went to, whatever the fields say later.
let target = { phone: '', country: '' };

onSubmit(ask, async () => {
  target = { phone: latinDigits(phone.value), country: country.value };
  await post('/v1/optout/start', target);
  ask.hidden = true;
  check.hidden = false;
  code.value = '';
  code.focus();
});

onSubmit(check, async () => {
  const typed = latinDigits(code.value).replace(/\D/g, '');
  if (typed.length !== 6) throw new Error('الكود 6 أرقام.');
  await post('/v1/optout/confirm', { ...target, code: typed });
  check.hidden = true;
  done.hidden = false;
  done.focus();
});

get('back').addEventListener('click', () => {
  error.textContent = '';
  check.hidden = true;
  ask.hidden = false;
  phone.focus();
});

export {};
