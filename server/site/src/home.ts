interface Call { number: string; badge: string; name: string; note: string; why?: [string, string] }

const calls: Record<string, Call> = {
  person: { number: '0100 ••• 4821', badge: 'شخص متأكد من رقمه', name: 'كريم عادل', note: 'مش مسجل عندك. هو اللي كاتب اسمه بنفسه.', why: ['سبب المكالمة', 'بخصوص الشقة اللي معروضة للإيجار'] },
  business: { number: '0122 ••• 3007', badge: 'نشاط موثق', name: 'صيدلية النور', note: 'راجعنا النشاط ورقمه.', why: ['سبب المكالمة', 'طلبك جاهز، والمندوب قدام البيت'] },
  scam: { number: '0155 ••• 9160', badge: 'خطر عالي', name: 'احتمال نصب', note: 'عدد اللي بلغوا عنه: 58', why: ['أكتر بلاغ عنه', 'ناس بلغت إنه نصاب'] },
  unknown: { number: '0111 ••• 2745', badge: 'مش مسجل عندك', name: 'رقم مش معروف', note: 'الرقم مش على التطبيق، أو صاحبه مخفي اسمه.' },
};

const card = document.querySelector<HTMLElement>('#card')!;
const number = document.querySelector<HTMLElement>('#number')!;

function line(tag: string, text: string, className = '') {
  const element = document.createElement(tag);
  element.textContent = text;
  element.className = className;
  return element;
}

/** Like the app: the card opens at once, and the answer lands a moment later. */
let answer = 0;
function ring(kind: string) {
  const call = calls[kind]!;
  clearTimeout(answer);
  number.textContent = call.number;
  card.className = 'card loading';
  card.replaceChildren(line('p', 'ثانية واحدة', 'badge'), line('p', 'بندوّر على الرقم', 'name'));
  answer = setTimeout(() => {
    card.className = `card ${kind}`;
    card.replaceChildren(line('p', call.badge, 'badge'), line('p', call.name, 'name'), line('p', call.note));
    if (call.why) {
      const why = line('div', '', 'why');
      why.append(line('span', call.why[0]), line('b', call.why[1]));
      card.append(why);
    }
  }, 700) as unknown as number;
}
document.querySelectorAll<HTMLInputElement>('[name=call]').forEach((input) => {
  input.addEventListener('change', () => ring(input.value));
  // The browser may bring back an earlier choice when the page is reloaded.
  if (input.checked && input.value !== 'person') ring(input.value);
});

const tags = document.querySelectorAll<HTMLButtonElement>('#tags button');
const count = document.querySelector<HTMLElement>('#count b')!;
tags.forEach((tag) => tag.addEventListener('click', () => {
  tags.forEach((t) => t.setAttribute('aria-pressed', String(t === tag)));
  const n = Number(tag.dataset.count);
  count.textContent = n === 1 ? 'واحد بس مسجلك كده' : n === 2 ? 'اتنين مسجلينك كده' : `${n} مسجلينك كده`;
}));

export {};
