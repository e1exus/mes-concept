export const people = ['Анна Волкова', 'Илья Соколов', 'Михаил Орлов', 'Елена Крылова'];
export const profiles = {
  organizer: { name: people[0], title: 'Организатор', person: 0, username: 'anna' },
  worker: { name: people[1], title: 'Сотрудник', person: 1, username: 'ilya' },
  admin: { name: 'Администратор', title: 'Администратор', person: null, username: 'admin' },
};
export const initialDay = '2026-11-18';
export const labels = {
  agreed: 'Согласована', proposed: 'Ожидает согласия', cancelled: 'Отменена',
  registered: 'Зарегистрирован', new: 'Не начата', active: 'В работе',
  done: 'Завершена', completed: 'Завершён', worked: 'Поработали',
  finished: 'Завершили', untouched: 'Не приступили',
};

export function dayOffset(day, amount) {
  const date = new Date(`${day}T12:00:00Z`);
  date.setUTCDate(date.getUTCDate() + amount);
  return date.toISOString().slice(0, 10);
}

export function printDay(day, options = { day: 'numeric', month: 'long' }) {
  return new Intl.DateTimeFormat('ru', { ...options, timeZone: 'UTC' }).format(new Date(`${day}T12:00:00Z`));
}

function seed() {
  const orders = [
    { id: 104, model: 'Лодка М-5', deadline: '2026-11-27', source: 'Прямой заказ', config: 'Алюминиевый корпус, раздельные консоли, серое покрытие.', status: 'active' },
    { id: 108, model: 'Лодка М-7', deadline: '2026-12-03', source: 'Сайт', config: 'Усиленный корпус, рундук в носовой части.', status: 'new' },
    { id: 112, model: 'Лодка М-3', deadline: '2026-11-25', source: 'Сайт', config: 'Базовая комплектация.', status: 'registered' },
    { id: 109, model: 'Лодка М-6', deadline: '2026-11-20', source: 'Прямой заказ', config: 'Усиленный корпус и нескользящая палуба.', status: 'active' },
    { id: 98, model: 'Лодка М-4', deadline: '2026-11-13', source: 'Прямой заказ', config: 'Алюминиевый корпус, консоль справа.', status: 'completed', accepted: true },
  ];
  const works = [
    { id: 21, orderId: 104, title: 'Шлифовка корпуса', stage: 'Подготовка корпуса', min: 2, status: 'active', description: 'Подготовить наружные швы и борта к грунтованию.' },
    { id: 22, orderId: 104, title: 'Проверка сварных швов', stage: 'Подготовка корпуса', min: 1, status: 'done' },
    { id: 23, orderId: 108, title: 'Сборка палубы', stage: 'Сборка', min: 2, status: 'new' },
    { id: 25, orderId: 109, title: 'Итоговая проверка корпуса', stage: 'Приёмочный контроль', min: 1, status: 'done' },
    { id: 24, orderId: 108, title: 'Разметка креплений', stage: 'Сборка', min: 1, status: 'new' },
  ];
  const sessions = [
    { id: 41, workId: 21, date: initialDay, start: '10:00', end: '12:00', members: [0, 1], accepted: [0, 1], status: 'agreed' },
    { id: 42, workId: 23, date: initialDay, start: '13:30', end: '15:00', members: [0, 1, 2], accepted: [0, 2], status: 'proposed' },
    { id: 43, workId: 24, date: initialDay, start: '08:00', end: '09:00', members: [1, 3], accepted: [1, 3], status: 'agreed' },
  ];
  const intervals = [0, 1, 2, 3].flatMap(person => [initialDay, dayOffset(initialDay, 1)].map((date, index) => ({
    id: 201 + person * 2 + index, person, date, start: '08:00', end: '18:00',
  })));
  const notices = [
    { id: 91, person: 1, sessionId: 42, title: 'Приглашение на сессию', text: 'Сборка палубы · 13:30–15:00', read: false },
    { id: 92, person: 1, sessionId: 43, kind: 'result-request', title: 'Запишите результат', text: 'Разметка креплений · 08:00–09:00', read: false },
    { id: 93, person: 0, sessionId: 41, title: 'Сессия согласована', text: 'Шлифовка корпуса · 10:00–12:00', read: false },
  ];
  const accounts = [
    { username: 'admin', role: 'ADMIN', enabled: true },
    { username: 'anna', role: 'PARTICIPANT', person: 0, manageOrders: true, plan: true, enabled: true },
    { username: 'ilya', role: 'PARTICIPANT', person: 1, manageOrders: false, plan: false, enabled: true },
  ];
  const history = [
    ...orders.map(o => ({ id: `order-${o.id}`, orderId: o.id, title: o.status === 'completed' ? 'Заказ завершён' : 'Заказ зарегистрирован', context: `Заказ №${o.id} · ${o.model}`, author: people[0], when: '16 ноября' })),
    ...works.map(w => ({ id: `work-${w.id}`, orderId: w.orderId, workId: w.id, title: w.status === 'done' ? 'Работа завершена' : 'Работа добавлена', context: w.title, author: people[0], when: '17 ноября' })),
  ].reverse();
  return { orders, works, sessions, intervals, notices, people, accounts, history, avatars: {}, notes: [], now: `${initialDay}T09:20` };
}

export function readDemo() {
  try {
    const saved = localStorage.getItem('mes-design-v1');
    return saved ? { ...seed(), ...JSON.parse(saved) } : seed();
  } catch {
    return seed();
  }
}

export const hasEnded = (session, now = `${initialDay}T09:20`) => `${session.date}T${session.end}` <= now;

export function availability(db, person, date, start, end, except) {
  if (!db.intervals.some(i => i.person === person && i.date === date && i.start <= start && i.end >= end)) {
    return 'Нет доступности';
  }
  if (db.sessions.some(s => s.id !== except && s.status === 'agreed' && s.date === date &&
    s.members.includes(person) && s.start < end && s.end > start)) {
    return 'Занят в другой сессии';
  }
  return '';
}
