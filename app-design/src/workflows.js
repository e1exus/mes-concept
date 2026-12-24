import { availability, labels, printDay, profiles } from './demo';

export const future = (session, now) => `${session.date}T${session.start}` > now;
export const sessionEnd = session => `${session.date}T${session.end}`;
export const closed = item => ['done', 'completed', 'cancelled'].includes(item.status);
export const nextId = () => crypto.randomUUID();

export function eventFor(db, title, { orderId, workId, detail, changes = [], extended = false, author = 'Система' } = {}) {
  const order = db.orders.find(item => item.id === orderId);
  const work = db.works.find(item => item.id === workId);
  return {
    id: nextId(), title, orderId, workId, detail, changes, extended, author,
    context: [order && `Заказ №${order.id} · ${order.model}`, work?.title].filter(Boolean).join(' / '),
    when: new Intl.DateTimeFormat('ru', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date()),
  };
}

export function changedFields(before = {}, after, fields) {
  const value = (key, item) => {
    if (item == null || item === '') return '';
    if (typeof item === 'boolean') return item ? 'Да' : 'Нет';
    if (key === 'status') return labels[item] ?? item;
    return item;
  };
  return Object.entries(fields).filter(([key]) => (before[key] ?? '') !== (after[key] ?? '')).map(([key, label]) => ({
    label, before: value(key, before[key]), after: value(key, after[key]),
  }));
}

export function cancel(db, kind, id, reason, person, author) {
  const work = kind === 'work' ? db.works.find(item => item.id === id) : kind === 'session'
    ? db.works.find(item => item.id === db.sessions.find(item => item.id === id)?.workId) : undefined;
  const orderId = kind === 'order' ? id : work?.orderId;
  const workIds = new Set(db.works.filter(item => !closed(item) && (kind === 'order' ? item.orderId === id : kind === 'work' && item.id === id)).map(item => item.id));
  const options = { detail: reason, author };
  const notices = [];
  const history = [];
  const sessions = db.sessions.map(session => {
    if (session.status === 'cancelled' || session.result || !(kind === 'session' ? session.id === id : workIds.has(session.workId) && future(session, db.now))) return session;
    const sessionWork = db.works.find(item => item.id === session.workId);
    for (const recipient of session.members.filter(member => member !== person)) {
      notices.push({ id: nextId(), person: recipient, title: 'Сессия отменена', text: `${sessionWork.title} · ${reason}`, read: false });
    }
    history.push(eventFor(db, 'Сессия отменена', { ...options, orderId: sessionWork.orderId, workId: sessionWork.id,
      changes: [{ label: 'Статус сессии', before: session.status === 'agreed' ? 'Согласована' : 'Ожидает согласия', after: 'Отменена' }] }));
    return { ...session, status: 'cancelled', reason };
  });
  const works = db.works.map(item => {
    if (!workIds.has(item.id)) return item;
    history.push(eventFor(db, 'Работа отменена', { ...options, orderId: item.orderId, workId: item.id,
      changes: [{ label: 'Статус работы', before: item.status === 'active' ? 'В работе' : 'Не начата', after: 'Отменена' }] }));
    return { ...item, status: 'cancelled', reason };
  });
  const orders = db.orders.map(order => kind === 'order' && order.id === id ? { ...order, status: 'cancelled', reason } : order);
  if (kind === 'order') history.unshift(eventFor(db, 'Заказ отменён', { ...options, orderId,
    changes: changedFields(db.orders.find(item => item.id === id), orders.find(item => item.id === id), { status: 'Статус заказа' }) }));
  return { ...db, orders, works, sessions, notices: [...notices, ...db.notices], history: [...history, ...db.history] };
}

const minute = time => Number(time.slice(0, 2)) * 60 + Number(time.slice(3));
const clock = value => `${String(Math.floor(value / 60)).padStart(2, '0')}:${String(value % 60).padStart(2, '0')}`;

export function alternativeSlots(db, session) {
  const duration = minute(session.end) - minute(session.start);
  const days = [...new Set(db.intervals.filter(item => item.person === session.members[0]).map(item => item.date))].sort();
  const slots = [];
  for (const date of days) {
    for (let start = 0; start + duration < 1440; start += 15) {
      const first = clock(start);
      const last = clock(start + duration);
      if (!future({ date, start: first }, db.now) || session.members.some(person => availability(db, person, date, first, last))) continue;
      slots.push({ date, start: first, end: last, text: `${printDay(date)} · ${first}–${last}` });
      if (slots.length === 3) return slots;
      start += Math.max(0, Math.ceil(duration / 15) * 15 - 15);
    }
  }
  return slots;
}

export function remind(db) {
  const notices = [...db.notices];
  for (const session of db.sessions) {
    const work = db.works.find(item => item.id === session.workId);
    const order = db.orders.find(item => item.id === work.orderId);
    if (session.status !== 'agreed' || session.result || closed(work) || closed(order) || sessionEnd(session) > db.now) continue;
    const elapsed = new Date(db.now) - new Date(sessionEnd(session));
    const reminders = [['result-request', 'Запишите результат', 0], ['result-reminder', 'По сессии ещё нет результата', 86_400_000]];
    for (const [kind, title, delay] of reminders) for (const person of session.accepted) {
      if (elapsed < delay || notices.some(n => n.kind === kind && n.sessionId === session.id && n.person === person)) continue;
      notices.unshift({ id: nextId(), person, kind, sessionId: session.id, title, text: `${work.title} · ${printDay(session.date)}`, read: false });
    }
  }
  return { ...db, notices };
}

export async function makeDemoCredential(password) {
  const salt = [...crypto.getRandomValues(new Uint8Array(16))];
  return { salt, verifier: await demoVerifier(password, salt) };
}

async function demoVerifier(password, salt) {
  const input = await crypto.subtle.importKey('raw', new TextEncoder().encode(password), 'PBKDF2', false, ['deriveBits']);
  const result = await crypto.subtle.deriveBits({ name: 'PBKDF2', hash: 'SHA-256', iterations: 600_000, salt: Uint8Array.from(salt) }, input, 256);
  return Array.from(new Uint8Array(result)).join('.');
}

export async function demoPasswordMatches(account, password) {
  return account.credential
    ? account.credential.verifier === await demoVerifier(password, account.credential.salt)
    : Object.values(profiles).some(profile => profile.username === account.username) && password === 'demo';
}
