import React, { useEffect, useRef, useState } from 'react';
import { createRoot } from 'react-dom/client';
import { Bell, CalendarDays, Check, ChevronDown, ClipboardList, Clock3, FlaskConical, History, LogOut, Menu, PanelLeftClose, PanelLeftOpen, Pencil, RefreshCw, Shield, Trash2, Users, WifiOff, X } from 'lucide-react';
import { availability, dayOffset, printDay, profiles, readDemo } from './demo';
import { Button, Directory, Empty, IconButton, Modal, Person, Planning, SessionDetail } from './ui';
import { AvailabilityPage, Employees, HistoryPage, Notices, OrderPage, Orders, WorkPage } from './pages';
import { EditForm } from './forms';
import { Accounts, AdminForm } from './admin';
import { CalendarPicker } from './calendar';
import { RecordForm } from './records';
import { downloadAttachment, removeAttachment, saveAttachment } from './attachments';
import { alternativeSlots, cancel, changedFields, closed, demoPasswordMatches, eventFor, future, makeDemoCredential, nextId, remind } from './workflows';
import './style.css';

const navigation = [
  ['plan', 'План', CalendarDays], ['orders', 'Заказы', ClipboardList], ['availability', 'Доступность', Clock3],
  ['employees', 'Сотрудники', Users], ['notices', 'Уведомления', Bell], ['accounts', 'Аккаунты', Shield], ['history', 'Журнал', History],
];
const getRole = () => {
  const role = localStorage.getItem('mes-design-role');
  return role || 'organizer';
};
let messageId = Date.now();
function sendNotices(db, session, actor, title, text, recipients = session.members) {
  const notices = recipients.filter(person => person !== actor).map(person => ({
    id: messageId++, person, title, text, sessionId: session.id, read: false,
  }));
  return [...notices, ...db.notices];
}

function App() {
  const [db, setDb] = useState(() => remind(readDemo()));
  const [role, setRole] = useState(getRole);
  const template = profiles[role];
  const account = db.accounts.find(item => role !== 'guest' && item.username === (template?.username ?? role) && item.enabled);
  const admin = account?.role === 'ADMIN';
  const organizer = Boolean(admin || account?.manageOrders);
  const planningRight = Boolean(admin || account?.plan);
  const canPlan = planningRight && account?.person != null;
  const profile = account && { ...template, username: account.username, person: account.person, name: db.people[account.person] || template?.name || account.username, title: admin ? 'Администратор' : organizer || planningRight ? 'Организатор' : 'Сотрудник' };
  const nav = navigation.filter(([key]) => ({
    orders: organizer, availability: profile?.person != null, employees: organizer || canPlan,
    accounts: admin, history: organizer,
  })[key] ?? true);
  const [route, setRoute] = useState([{ page: admin ? 'orders' : 'plan' }]);
  const { page, id } = route.at(-1);
  const [mode, setMode] = useState(organizer || planningRight || profile?.person == null ? 'team' : 'mine');
  const today = db.now.slice(0, 10);
  const [day, setDay] = useState(today);
  const [filter, setFilter] = useState('all');
  const [archive, setArchive] = useState(false);
  const [selected, setSelected] = useState(41);
  const [mobileDetail, setMobileDetail] = useState(false);
  const [form, setForm] = useState(null);
  const [dialog, setDialog] = useState(null);
  const [toast, setToast] = useState('');
  const [outcome, setOutcome] = useState(null);
  const [loadState, setLoadState] = useState('');
  const [failOffer, setFailOffer] = useState(null);
  const [failAlternatives, setFailAlternatives] = useState(false);
  const [loginMessage, setLoginMessage] = useState('');
  const [record, setRecord] = useState(null);
  const mainRef = useRef(null);
  const [collapsed, setCollapsed] = useState(() => localStorage.getItem('mes-design-sidebar') === 'compact');
  const [extended, setExtended] = useState(false);
  const [avatarError, setAvatarError] = useState('');
  useEffect(() => { localStorage.setItem('mes-design-sidebar', collapsed ? 'compact' : ''); }, [collapsed]);

  useEffect(() => { localStorage.setItem('mes-design-v1', JSON.stringify(db)); }, [db]);
  useEffect(() => {
    const reload = event => {
      if (event.key === 'mes-design-v1' && event.newValue) setDb(readDemo());
    };
    window.addEventListener('storage', reload);
    return () => window.removeEventListener('storage', reload);
  }, []);
  useEffect(() => {
    const headings = mainRef.current?.querySelectorAll(page === 'plan' && mobileDetail ? '.session-heading h2, h1' : 'h1, h2');
    const visible = [...(headings ?? [])].filter(heading => heading.getClientRects().length);
    const element = page === 'plan' && mobileDetail ? visible.at(-1) : visible[0];
    if (!element || document.querySelector('dialog[open]')) return;
    element.setAttribute('tabindex', '-1');
    element.focus({ preventScroll: true });
  }, [page, id, mobileDetail]);
  useEffect(() => { localStorage.setItem('mes-design-role', role); }, [role]);
  useEffect(() => {
    if (!toast) return;
    const timeout = setTimeout(() => setToast(''), 3500);
    return () => clearTimeout(timeout);
  }, [toast]);

  const open = (next, key) => {
    setRoute(current => [...current, { page: next, id: key }]);
    window.scrollTo(0, 0);
  };
  const root = next => {
    setRoute([{ page: next }]);
    setMobileDetail(false);
    window.scrollTo(0, 0);
  };
  const back = () => setRoute(current => current.length > 1 ? current.slice(0, -1) : [{ page: 'plan' }]);
  const pickRole = next => {
    setRole(next);
    const target = db.accounts.find(item => item.username === (profiles[next]?.username ?? next));
    const manager = target?.role === 'ADMIN' || target?.manageOrders || target?.plan;
    setMode(manager || target?.person == null ? 'team' : 'mine');
    setSelected(next === 'organizer' ? 41 : null);
    setDay(today);
    setFilter('all');
    setArchive(false);
    setDialog(null);
    setRecord(null);
    setForm(null);
    setLoginMessage('');
    setOutcome(null);
    setExtended(false);
    root(target?.role === 'ADMIN' ? 'orders' : 'plan');
  };
  const showSession = sessionId => {
    if (page !== 'plan') open('session', sessionId);
    else {
      setSelected(sessionId);
      setMobileDetail(true);
    }
  };
  const changeDay = next => { setDay(next); setSelected(null); setMobileDetail(false); };
  const propose = (work, entity, type = 'propose') => setForm({ type, work, entity });
  const consumeFailure = () => {
    const current = failOffer;
    setFailOffer(null);
    return current;
  };
  const fakeLoad = fail => {
    setLoadState('loading');
    setTimeout(() => setLoadState(fail ? 'error' : ''), 700);
  };
  const ask = (title, text, action, callback) => setDialog({ title, text, action, callback });

  function commit(next, title, options = {}) {
    const previousNotices = new Set(db.notices.map(notice => notice.id));
    const withReminders = remind(next);
    const noticeEvents = withReminders.notices.filter(notice => !previousNotices.has(notice.id)).map(notice => eventFor(withReminders, 'Уведомление создано', {
      orderId: notice.orderId ?? options.orderId, workId: notice.workId ?? options.workId, detail: notice.title, extended: true,
    }));
    const history = title ? [eventFor(next, title, { ...options, author: profile.name }), ...noticeEvents, ...next.history] : [...noticeEvents, ...next.history];
    setDb({ ...withReminders, history });
  }

  function updateInterval(interval, removed = false) {
    const previous = db.intervals.find(item => item.id === interval.id);
    const replacement = { id: interval.id, person: profile.person, date: interval.date, start: interval.start, end: interval.end };
    const intervals = removed ? db.intervals.filter(i => i.id !== interval.id) :
      [...db.intervals.filter(i => i.id !== interval.id), replacement];
    let next = { ...db, intervals };
    const conflicts = db.sessions.filter(s => !s.result && s.status !== 'cancelled' &&
      s.members.includes(profile.person) && (s.date === previous?.date || s.date === replacement.date) && future(s, db.now) &&
      !intervals.some(i => i.person === profile.person && i.date === s.date && i.start <= s.start && i.end >= s.end));
    const affected = conflicts.map(session => {
      if (session.status === 'proposed') return { sessionId: session.id, alternatives: [] };
      next = cancel(next, 'session', session.id, `Изменилась доступность · ${profile.name}`, profile.person, profile.name);
      return { sessionId: session.id, alternatives: [], alternativesFailed: failAlternatives };
    });
    for (const impact of affected) {
      if (!impact.alternativesFailed && next.sessions.find(item => item.id === impact.sessionId).status === 'cancelled') {
        impact.alternatives = alternativeSlots(next, db.sessions.find(item => item.id === impact.sessionId));
      }
    }
    setFailAlternatives(false);
    commit(next, removed ? 'Интервал удалён' : 'Доступность обновлена', {
      detail: `${printDay(interval.date)} · ${interval.start}–${interval.end}`, extended: true,
      changes: changedFields(previous, removed ? {} : replacement, { date: 'Дата', start: 'Начало', end: 'Окончание' }),
    });
    setOutcome({ removed, affected });
  }

  function showSavedOffer(session) {
    if (page === 'plan' && day === session.date && mode === 'team' && filter === 'all') showSession(session.id);
    else if (page === 'session') setRoute(current => [...current.slice(0, -1), { page: 'session', id: session.id }]);
    else open('session', session.id);
    setToast(session.status === 'agreed' ? 'Сессия согласована' : 'Предложение отправлено');
  }

  function findOffer(id) {
    const latest = readDemo();
    const session = latest.sessions.find(item => item.id === id);
    if (!session) return false;
    setDb(latest);
    setForm(null);
    showSavedOffer(session);
    return true;
  }

  function saveRecord(values) {
    const { type, kind, id, item } = record;
    setRecord(null);
    if (type === 'cancel') {
      const current = ({ order: db.orders, work: db.works, session: db.sessions })[kind].find(entry => entry.id === id);
      if (!current || closed(current) || current.result || (kind === 'session' ? !planningRight : !organizer)) return;
      commit(cancel(db, kind, id, values.text, profile.person, profile.name));
      if (kind === 'session' && page === 'plan') open('session', id);
      setToast('Отмена сохранена');
    } else if (type === 'note') {
      const work = kind === 'work' ? db.works.find(entry => entry.id === id) : undefined;
      const orderId = work?.orderId ?? id;
      const note = { ...values, orderId, workId: work?.id, id: item?.id ?? nextId(), author: profile.name };
      const notes = item ? db.notes.map(entry => entry.id === item.id ? note : entry) : [note, ...db.notes];
      commit({ ...db, notes }, item ? 'Заметка изменена' : 'Заметка добавлена', { orderId, workId: work?.id,
        changes: changedFields(item, note, { category: 'Тип', title: 'Название', text: 'Текст заметки' }) });
      setToast('Заметка сохранена');
    } else if (type === 'feedback' && organizer) {
      const current = db.orders.find(entry => entry.id === id);
      const updated = { ...current, feedback: values.text };
      commit({ ...db, orders: db.orders.map(entry => entry.id === id ? updated : entry) }, 'Отзыв изменён', {
        orderId: id, changes: changedFields(current, updated, { feedback: 'Отзыв клиента' }),
      });
      setToast('Отзыв сохранён');
    } else if (type === 'comment') {
      const session = db.sessions.find(entry => entry.id === id);
      if (!session?.result || session.result.person === profile.person || !session.accepted.includes(profile.person)) return;
      const work = db.works.find(entry => entry.id === session.workId);
      const comment = { id: nextId(), person: profile.person, text: values.text };
      const result = { ...session.result, comments: [...(session.result.comments || []), comment] };
      commit({ ...db, sessions: db.sessions.map(entry => entry.id === id ? { ...session, result } : entry) }, 'Результат дополнен комментарием', {
        orderId: work.orderId, workId: work.id, detail: values.text,
      });
      setToast('Комментарий добавлен');
    }
  }

  async function saveForm(v, deferred = false) {
    const { type, work, entity, orderId } = form;
    if (type === 'order' || type === 'editOrder') {
      const attachmentId = v.file ? nextId() : v.filename ? entity?.attachmentId : undefined;
      if (v.file) await saveAttachment(attachmentId, v.file);
      if (entity?.attachmentId && entity.attachmentId !== attachmentId) await removeAttachment(entity.attachmentId);
      const order = { ...entity, id: entity?.id ?? Math.max(...db.orders.map(o => o.id)) + 1, model: v.model, source: v.source,
        config: v.config, filename: v.filename, attachmentId, deadline: v.deadline, description: v.description, status: entity?.status ?? 'registered' };
      commit({ ...db, orders: entity ? db.orders.map(o => o.id === order.id ? order : o) : [order, ...db.orders] },
        entity ? 'Заказ изменён' : 'Заказ зарегистрирован', { orderId: order.id, detail: v.reason, changes: changedFields(entity, order, { model: 'Модель', source: 'Источник', config: 'Конфигурация', filename: 'Документ', deadline: 'Срок', description: 'Описание' }) });
      if (!entity) open('order', order.id);
      setToast(entity ? 'Заказ обновлён' : 'Заказ создан');
    } else if (type === 'work' || type === 'editWork') {
      const item = { id: v.id, orderId, title: v.title, stage: v.stage, min: v.min, deadline: v.deadline, description: v.description, status: entity?.status ?? 'new' };
      const order = db.orders.find(entry => entry.id === orderId);
      const firstWork = !entity && order.status === 'registered';
      const history = firstWork ? [eventFor(db, 'Статус заказа изменён', { orderId, author: profile.name,
        changes: [{ label: 'Статус заказа', before: 'Зарегистрирован', after: 'Не начат' }] }), ...db.history] : db.history;
      commit({ ...db, history, works: entity ? db.works.map(w => w.id === item.id ? item : w) : [...db.works, item],
        orders: db.orders.map(o => o.id === orderId && firstWork ? { ...o, status: 'new' } : o) }, entity ? 'Работа изменена' : 'Работа добавлена', { orderId, workId: item.id, changes: changedFields(entity, item, { title: 'Название', stage: 'Этап', min: 'Участники', deadline: 'Срок', description: 'Описание' }) });
      if (!entity) open('work', item.id);
      setToast(entity ? 'Работа обновлена' : 'Работа добавлена');
    } else if (type === 'interval' || type === 'editInterval') {
      updateInterval(v);
    } else if (type === 'result') {
      const activeDb = readDemo();
      const session = activeDb.sessions.find(item => item.id === entity.id);
      if (!session || session.result || session.status !== 'agreed') {
        setDb(activeDb);
        setForm(null);
        setToast('Состояние сессии изменилось. Показаны сохранённые данные.');
        return;
      }
      const currentWork = db.works.find(w => w.id === entity.workId);
      const result = { type: v.resultType, text: v.text, person: profile.person, time: db.now.slice(11), comments: [] };
      const status = { worked: 'active', finished: 'done' }[v.resultType];
      const order = db.orders.find(item => item.id === currentWork.orderId);
      if (closed(currentWork) || closed(order) || !session.accepted.includes(profile.person)) {
        setForm(null);
        setToast('Результат по этой сессии уже недоступен.');
        return;
      }
      const history = status && order.status !== 'active' ? [eventFor(db, 'Статус заказа изменён', {
        orderId: order.id, author: profile.name, changes: [{ label: 'Статус заказа', before: 'Не начат', after: 'Активен' }],
      }), ...db.history] : db.history;
      commit({ ...db, history, sessions: db.sessions.map(s => s.id === entity.id ? { ...s, result } : s),
        works: db.works.map(w => w.id === currentWork.id && status ? { ...w, status } : w),
        orders: db.orders.map(o => o.id === currentWork.orderId && status ? { ...o, status: 'active' } : o) }, 'Результат сессии сохранён', {
        orderId: currentWork.orderId, workId: currentWork.id, detail: v.text, extended: v.resultType === 'untouched',
        changes: status ? changedFields(currentWork, { status }, { status: 'Статус работы' }) : [],
      });
      setToast('Результат сохранён');
    } else {
      const accepted = v.members.filter(person => person === profile.person);
      const session = { id: type === 'move' ? nextId() : v.id, workId: work.id, date: v.date, start: v.start, end: v.end, members: v.members, accepted,
        status: accepted.length === v.members.length ? 'agreed' : 'proposed' };
      const next = type === 'move' ? cancel(db, 'session', entity.id, v.reason, profile.person, profile.name) : { ...db };
      next.notices = sendNotices(next, session, profile.person, 'Приглашение на сессию', `${work.title} · ${v.start}–${v.end}`);
      commit({ ...next, sessions: [...next.sessions, session] }, type === 'move' ? 'Сессия перенесена' : 'Сессия предложена', { orderId: work.orderId, workId: work.id, detail: v.reason, extended: true, changes: type === 'move' ? changedFields(entity, session, { date: 'Дата', start: 'Начало', end: 'Окончание' }) : [] });
      if (!deferred) showSavedOffer(session);
    }
    if (!deferred) setForm(null);
  }

  function respond(session, agree) {
    const work = db.works.find(w => w.id === session.workId);
    if (!agree) {
      ask('Отказаться от участия?', 'Сессия будет отменена для всех участников. Работа останется в плане производства.', 'Отказаться', () => {
        commit({ ...db, sessions: db.sessions.map(s => s.id === session.id ? { ...s, status: 'cancelled', reason: `Участник отказался · ${profile.name}` } : s),
          notices: sendNotices(db, session, profile.person, 'Сессия отменена', work.title) }, 'Сессия отменена', { orderId: work.orderId, workId: work.id, detail: 'Участник отказался' });
        setToast('Сессия отменена');
        if (page === 'plan') open('session', session.id);
      });
      return;
    }
    if (session.members.some(person => availability(db, person, session.date, session.start, session.end, session.id))) {
      setDialog({ title: 'Время больше не подходит', text: 'У одного из участников изменились доступность или план. Откройте актуальную сессию или свяжитесь с организатором.' });
      return;
    }
    const accepted = [...new Set([...session.accepted, profile.person])];
    const agreed = accepted.length === session.members.length;
    commit({ ...db, sessions: db.sessions.map(s => s.id === session.id ? { ...s, accepted, status: agreed ? 'agreed' : 'proposed' } : s),
      notices: agreed ? sendNotices(db, session, profile.person, 'Сессия согласована', work.title) : db.notices }, agreed ? 'Сессия согласована' : 'Участие подтверждено', { orderId: work.orderId, workId: work.id, extended: true });
    setToast(agreed ? 'Сессия согласована' : 'Участие подтверждено');
  }

  if (!profile) return <Login onLogin={pickRole} accounts={db.accounts} message={loginMessage} />;
  const navPage = route[0].page;
  const ownNotice = notice => notice.username ? notice.username === profile.username : notice.person === profile.person;
  const unread = db.notices.filter(n => ownNotice(n) && !n.read).length;
  const selectedSession = db.sessions.find(s => s.id === selected && s.date === day && s.status !== 'cancelled' &&
    (mode === 'mine' ? s.members.includes(profile.person) : filter === 'all' || s.members.includes(Number(filter))));

  const detail = (s, close, full = false) => <SessionDetail key={s.id} session={s} db={db} canManage={organizer} canPlan={canPlan} profile={profile} onClose={close} full={full}
    onPerson={organizer || canPlan ? person => open('employee', person) : undefined}
    onCancel={planningRight ? () => setRecord({ type: 'cancel', kind: 'session', id: s.id }) : undefined}
    onComment={() => setRecord({ type: 'comment', id: s.id })}
    onWork={key => open('work', key)} onRespond={agree => respond(s, agree)} onAction={action => {
      const work = db.works.find(w => w.id === s.workId);
      if (action === 'result') setForm({ type: 'result', entity: s });
      else if (action === 'move') propose(work, s, 'move');
      else setForm({ type: 'propose', work, defaults: { date: alternativeSlots(db, s)[0]?.date || today, start: s.start, end: s.end, members: s.members } });
    }} />;

  const profileDialog = () => { setAvatarError(''); setDialog({ type: 'profile' }); };
  const avatarKey = profile.person ?? profile.username;
  const avatarDirectory = { people: db.people, avatars: { ...db.avatars, [profile.person]: db.avatars[avatarKey] } };
  const setAvatar = file => {
    if (!file) return;
    if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type) || file.size > 5_000_000) {
      setAvatarError('Выберите PNG, JPG или WebP до 5 МБ.');
      return;
    }
    createImageBitmap(file).then(source => {
      const canvas = document.createElement('canvas');
      canvas.width = canvas.height = 144;
      const size = Math.min(source.width, source.height);
      canvas.getContext('2d').drawImage(source, (source.width - size) / 2, (source.height - size) / 2, size, size, 0, 0, 144, 144);
      source.close();
      setDb(current => ({ ...current, avatars: { ...current.avatars, [avatarKey]: canvas.toDataURL('image/webp', .82) } }));
      setAvatarError('');
    }).catch(() => setAvatarError('Не удалось открыть изображение.'));
  };
  const addHistory = (type, key) => { setExtended(false); open(type, key); };
  const closeDialog = () => setDialog(null);
  let content;
  if (page === 'plan') content = <Planning db={db} mode={mode} setMode={setMode} day={day} setDay={changeDay} filter={filter} setFilter={setFilter} profile={profile}
    onOpen={showSession} today={today} showOrder={organizer} selected={selectedSession?.id} onPickDay={() => setDialog({ type: 'calendar' })}
    loadState={loadState} retry={() => fakeLoad(false)} clearFilter={() => setFilter('all')}
    detail={selectedSession && <div className={`plan-detail-wrap ${mobileDetail ? 'mobile-open' : ''}`}>{detail(selectedSession, () => { setSelected(null); setMobileDetail(false); })}</div>} />;
  if (page === 'orders' && organizer) content = <Orders db={db} archive={archive} setArchive={setArchive} organizer={organizer}
    onAdd={() => setForm({ type: 'order' })} onOpen={key => open('order', key)} />;
  if (page === 'order' && organizer) {
    const order = db.orders.find(o => o.id === id);
    if (order) content = <OrderPage order={order} db={db} organizer={organizer} back={back} onHistory={() => addHistory('orderHistory', id)} onCancel={() => setRecord({ type: 'cancel', kind: 'order', id })}
      onNote={item => setRecord({ type: 'note', kind: 'order', id, item })}
      onFeedback={() => setRecord({ type: 'feedback', id, item: { text: order.feedback } })}
      onDownload={async () => {
        try {
          if (!order.attachmentId || !await downloadAttachment(order.attachmentId, order.filename)) setToast('Файл недоступен. Прикрепите его заново.');
        } catch { setToast('Не удалось скачать файл.'); }
      }}
      onWork={key => open('work', key)}
      onEdit={() => setForm({ type: 'editOrder', entity: order })} onAdd={() => setForm({ type: 'work', orderId: id })}
      onAccept={() => ask('Подтвердить приёмку?', 'Подтвердите, что лодка передана клиенту и клиент её принял.', 'Подтвердить приёмку', () => {
        commit({ ...db, orders: db.orders.map(o => o.id === id ? { ...o, accepted: true } : o) }, 'Приёмка подтверждена', { orderId: id, changes: [{ label: 'Приёмка', before: 'Ожидается', after: 'Подтверждена' }] });
        setToast('Приёмка подтверждена');
      })}
      onComplete={() => ask('Завершить заказ?', 'Заказ перейдёт в архив. Работы и результаты останутся доступны для просмотра.', 'Завершить заказ', () => {
        const notices = order.feedback ? db.notices : [{ id: nextId(), username: profile.username, orderId: id, title: 'Можно запросить отзыв клиента', text: order.model, read: false }, ...db.notices];
        commit({ ...db, notices, orders: db.orders.map(o => o.id === id ? { ...o, status: 'completed' } : o) },
          'Заказ завершён', { orderId: id, changes: [{ label: 'Статус заказа', before: 'Активен', after: 'Завершён' }] });
        setToast('Заказ завершён');
      })}
      onArchive={() => { setArchive(true); root('orders'); }} />;
  }
  if (page === 'work') {
    const work = db.works.find(w => w.id === id);
    if (work) content = <WorkPage work={work} db={db} organizer={organizer} canPlan={canPlan} canSeeOrder={organizer} back={back} onHistory={() => addHistory('workHistory', id)} onCancel={() => setRecord({ type: 'cancel', kind: 'work', id })}
      onNote={item => setRecord({ type: 'note', kind: 'work', id, item })} onOrder={() => open('order', work.orderId)}
      onSession={showSession} onPropose={() => propose(work)} onEdit={() => setForm({ type: 'editWork', entity: work, orderId: work.orderId })} />;
  }
  if (page === 'session') {
    const session = db.sessions.find(s => s.id === id);
    if (session) content = <div className="standalone-detail">{detail(session, back, true)}</div>;
  }
  if (page === 'notices') content = <Notices notices={db.notices.filter(ownNotice)}
    onRead={id => {
      const target = db.notices.filter(notice => ownNotice(notice) && !notice.read && (id == null || notice.id === id));
      const ids = new Set(target.map(notice => notice.id));
      const history = target.map(notice => eventFor(db, 'Уведомление прочитано', {
        orderId: notice.orderId, workId: notice.workId, detail: notice.title, extended: true, author: profile.name,
      }));
      setDb({ ...db, notices: db.notices.map(notice => ids.has(notice.id) ? { ...notice, read: true } : notice), history: [...history, ...db.history] });
    }} />;
  if (page === 'availability' && profile.person != null) content = <AvailabilityPage db={db} person={profile.person} today={today} own outcome={outcome} onSession={showSession}
    onAlternative={canPlan ? (session, slot) => setForm({ type: 'propose', work: db.works.find(w => w.id === session.workId), defaults: { ...slot, members: session.members } }) : undefined}
    onAdd={() => setForm({ type: 'interval' })} onInterval={entity => setDialog({ type: 'interval', entity })} />;
  if (page === 'employees' && (organizer || canPlan)) content = <Employees db={db} onOpen={key => open('employee', key)}
    onAdd={admin ? () => setDialog({ type: 'employee' }) : undefined} />;
  if (page === 'employee' && (organizer || canPlan)) content = <AvailabilityPage db={db} person={id} today={today} back={back} />;
  if (page === 'accounts' && admin) content = <Accounts db={db} username={profile.username} onAdd={() => setDialog({ type: 'account' })} onEdit={item => setDialog({ type: 'account', item })} />;
  if ((page === 'history' && organizer) || (page === 'orderHistory' && organizer) || page === 'workHistory') {
    const general = page === 'history';
    const order = db.orders.find(item => item.id === id);
    const work = db.works.find(item => item.id === id);
    const events = db.history.filter(event => (admin && extended || !event.extended) &&
      (general || (page === 'orderHistory' ? event.orderId === id : event.workId === id)));
    content = <HistoryPage key={page + id} events={organizer ? events : events.map(event => ({ ...event, context: work?.title }))} title={general ? 'Журнал событий' : order ? `История заказа №${order.id}` : `История · ${work?.title || 'Работа'}`}
      back={general ? undefined : back} onWork={page === 'orderHistory' ? key => open('work', key) : undefined} extended={extended} setExtended={admin ? setExtended : undefined} />;
  }

  const quickSections = ['plan', 'availability', 'notices'];
  const mobilePrimary = quickSections.flatMap(key => nav.filter(item => item[0] === key));
  const mobileSecondary = nav.filter(([key]) => !quickSections.includes(key));
  const goToSection = key => {
    if (key === 'availability') setOutcome(null);
    if (key === 'history') setExtended(false);
    closeDialog();
    root(key);
  };
  const navButton = ([key, title, Icon]) => <button key={key} type="button" aria-label={title} title={title}
    aria-current={navPage === key ? 'page' : undefined} onClick={() => goToSection(key)}>
    <Icon size={20} aria-hidden="true" /><span className="nav-label">{title}</span>
    {key === 'notices' && unread > 0 && <span className="nav-count" aria-hidden="true">{unread}</span>}
  </button>;

  return <Directory.Provider value={avatarDirectory}><div className={`shell ${collapsed ? 'collapsed' : ''}`}>
    <aside className="sidebar">
      <div className="sidebar-top"><IconButton icon={collapsed ? PanelLeftOpen : PanelLeftClose} label={collapsed ? 'Развернуть меню' : 'Свернуть меню'} onClick={() => setCollapsed(!collapsed)} /></div>
      <nav className="main-nav" aria-label="Основная навигация">{nav.map(navButton)}</nav>
      <div className="sidebar-end">
        <IconButton icon={FlaskConical} label="Демо-режим" onClick={() => setDialog({ type: 'demo' })} />
        <button className="sidebar-profile" type="button" aria-label="Меню аккаунта" title={profile.name} onClick={profileDialog}>
          <span className="profile-control"><Person person={profile.person} /><ChevronDown size={14} className="profile-chevron" aria-hidden="true" /></span>
          <span className="profile-name"><b>{profile.name}</b><small>{admin ? 'Администратор' : profile.title}</small></span>
        </button>
      </div>
    </aside>
    <nav className="mobile-nav" aria-label="Основная навигация" style={{ '--quick-count': mobilePrimary.length }}>
      {mobilePrimary.map(navButton)}
      <button type="button" aria-haspopup="dialog" aria-expanded={dialog?.type === 'navigation'}
        className={mobileSecondary.some(([key]) => key === navPage) ? 'menu-current' : undefined}
        onClick={() => setDialog({ type: 'navigation' })}>
        <Menu size={20} aria-hidden="true" /><span className="nav-label">Меню</span>
      </button>
      <button className="mobile-account" type="button" aria-label="Меню аккаунта" title={profile.name} onClick={profileDialog}>
        <span className="profile-control"><Person person={profile.person} /><ChevronDown size={14} aria-hidden="true" /></span>
      </button>
    </nav>
    <main ref={mainRef} className={`workspace ${page === 'plan' && selectedSession && mobileDetail ? 'show-mobile-detail' : ''}`}>
      {content || <div className="panel"><Empty title="Запись недоступна" action={<Button onClick={back}>Назад</Button>} /></div>}
    </main>
    {toast && <div className="toast" role="status"><Check size={18} /> {toast}<IconButton icon={X} label="Закрыть сообщение" onClick={() => setToast('')} /></div>}
    {form && <EditForm form={form} db={db} day={day} profile={profile} onClose={() => setForm(null)} onSave={saveForm} useFailure={consumeFailure} onFindOffer={findOffer} />}
    {record && <RecordForm record={record} onClose={() => setRecord(null)} onSave={saveRecord} />}
    {dialog?.type === 'navigation' && <Modal title="Меню" onClose={closeDialog}>
      <nav className="menu-list mobile-menu-list" aria-label="Дополнительные разделы">
        {mobileSecondary.map(([key, title, Icon]) => <Button key={key} icon={Icon}
          aria-current={navPage === key ? 'page' : undefined} onClick={() => goToSection(key)}>{title}</Button>)}
        <Button icon={FlaskConical} onClick={() => setDialog({ type: 'demo' })}>Демо-режим</Button>
      </nav>
    </Modal>}
    {dialog?.type === 'calendar' && <CalendarPicker day={day} today={today} onClose={closeDialog} onPick={date => { changeDay(date); closeDialog(); }} />}
    {dialog?.type === 'interval' && <Modal title="Интервал доступности" onClose={closeDialog}>
      <p className="muted">{printDay(dialog.entity.date)} · {dialog.entity.start}–{dialog.entity.end}</p>
      <div className="dialog-actions">
        <Button icon={Trash2} onClick={() => {
          const interval = dialog.entity;
          ask('Удалить интервал?', 'Связанные сессии могут быть отменены, если вы больше не доступны.', 'Удалить интервал', () => updateInterval(interval, true));
        }}>Удалить</Button>
        <Button icon={Pencil} kind="primary" onClick={() => { setForm({ type: 'editInterval', entity: dialog.entity }); closeDialog(); }}>Изменить интервал</Button>
      </div>
    </Modal>}
    {['employee', 'account'].includes(dialog?.type) && admin && <AdminForm type={dialog.type} account={dialog.item} db={db} close={closeDialog} save={async values => {
      if (dialog.type === 'employee') commit({ ...db, people: [...db.people, values.username] }, 'Сотрудник добавлен', { detail: values.username, extended: true });
      else {
        const { password, ...rest } = values;
        const credential = password ? await makeDemoCredential(password) : dialog.item?.credential;
        const item = { ...rest, credential, person: values.person === '' || values.person == null ? null : Number(values.person) };
        const accounts = dialog.item ? db.accounts.map(existing => existing.username === item.username ? item : existing) : [...db.accounts, item];
        commit({ ...db, accounts }, dialog.item ? 'Доступ изменён' : 'Аккаунт создан', { detail: item.username, extended: true,
          changes: changedFields(dialog.item, item, { role: 'Роль', person: 'Сотрудник', manageOrders: 'Управление заказами', plan: 'Планирование', enabled: 'Доступ' }) });
      }
      closeDialog();
      setToast('Изменения сохранены');
    }} />}
    {dialog?.type === 'profile' && <Modal title="Профиль" onClose={closeDialog}>
      <div className="profile-summary"><Person person={profile.person} /><div><strong>{profile.name}</strong><p className="muted">{admin ? 'Администратор' : profile.title}</p></div></div>
      <label className="field">Аватар<small className="field-hint">Загрузите фото в PNG, JPG или WebP до 5 МБ.</small>
        <input type="file" accept="image/png,image/jpeg,image/webp" onChange={event => setAvatar(event.target.files[0])} /></label>
      {avatarError && <p className="field-error" role="alert">{avatarError}</p>}
      <div className="dialog-actions">
        {db.avatars[avatarKey] && <Button onClick={() => setDb({ ...db, avatars: { ...db.avatars, [avatarKey]: null } })}>Убрать аватар</Button>}
        <Button icon={LogOut} onClick={() => pickRole('guest')}>Выйти</Button>
      </div>
    </Modal>}
    {dialog?.type === 'demo' && <Modal title="Демо-режим" onClose={closeDialog}>
      <p className="muted">Посмотрите интерфейс под разными ролями или воспроизведите сбой.</p>
      <div className="menu-list">
        {Object.entries(profiles).map(([key, item]) => <Button key={key} disabled={!db.accounts.some(a => a.username === item.username && a.enabled) || key === role} onClick={() => pickRole(key)}>{item.title}</Button>)}
        <Button icon={WifiOff} aria-pressed={failOffer === 'lost'} onClick={() => { setFailOffer('lost'); closeDialog(); setToast('У следующего предложения будет сбой'); }}>Сбой при следующем предложении</Button>
        <Button icon={RefreshCw} onClick={() => { closeDialog(); root('plan'); fakeLoad(true); }}>Сбой загрузки плана</Button>
        <Button icon={WifiOff} onClick={() => { setFailOffer('saved'); closeDialog(); setToast('Сохранится предложение, потеряется ответ'); }}>Потерять ответ после записи</Button>
        <Button icon={WifiOff} onClick={() => { setFailOffer('offline'); closeDialog(); setToast('Первая проверка предложения завершится сбоем'); }}>Сбой при проверке предложения</Button>
        <Button icon={WifiOff} onClick={() => { setFailAlternatives(true); closeDialog(); setToast('Следующий поиск вариантов завершится сбоем'); }}>Сбой подбора альтернатив</Button>
        <Button icon={Clock3} onClick={() => {
          const next = dayOffset(today, 1);
          commit({ ...db, now: `${next}T${db.now.slice(11)}` });
          changeDay(next);
          root('plan');
          closeDialog();
          setToast('Демо-время сдвинуто на сутки');
        }}>Перейти на сутки вперёд</Button>
        <Button icon={LogOut} onClick={() => {
          pickRole('guest');
          setLoginMessage('Сессия истекла. Войдите снова.');
        }}>Завершить демо-сессию</Button>
      </div>
    </Modal>}
    {dialog && !dialog.type && <Modal title={dialog.title} onClose={() => setDialog(null)}>
      <p className="muted">{dialog.text}</p><div className="dialog-actions">
        <Button onClick={() => setDialog(null)}>{dialog.callback ? 'Вернуться' : 'Закрыть'}</Button>
        {dialog.callback && <Button kind="primary" onClick={() => { setDialog(null); dialog.callback(); }}>{dialog.action}</Button>}
      </div>
    </Modal>}
  </div></Directory.Provider>;
}

function Login({ onLogin, accounts, message }) {
  const [login, setLogin] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  return <main className="login-page"><section className="panel login-panel">
    <h1>Вход в рабочее пространство</h1>{message && <p className="callout amber" role="status">{message}</p>}
    <form className="edit-form" onSubmit={async event => {
      event.preventDefault();
      if (busy) return;
      setBusy(true);
      try {
        const account = accounts.find(item => item.enabled && item.username === login.trim());
        if (!account || !await demoPasswordMatches(account, password)) setError('Проверьте логин, пароль и доступ к аккаунту.');
        else onLogin(Object.keys(profiles).find(key => profiles[key].username === account.username) ?? account.username);
      } catch {
        setError('Не удалось выполнить вход. Попробуйте ещё раз.');
      } finally {
        setBusy(false);
      }
    }}>
      <label className="field"><span>Логин</span><small className="field-hint">Введите имя, выданное администратором.</small><input autoComplete="username" value={login} onChange={event => setLogin(event.target.value)} /></label>
      <label className="field"><span>Пароль</span><small className="field-hint">Введите пароль своего аккаунта.</small><input type="password" autoComplete="current-password" value={password} onChange={event => setPassword(event.target.value)} /></label>
      {error && <p className="field-error" role="alert">{error}</p>}
      <Button kind="primary" type="submit" disabled={busy}>{busy ? 'Входим…' : 'Войти'}</Button>
    </form>
    <div className="callout"><strong>Демонстрационные аккаунты</strong><p>Организатор: anna · Сотрудник: ilya<br />Администратор: admin · Пароль: demo</p>
      <div className="login-actions">{Object.entries(profiles).map(([key, item]) => <Button key={key} disabled={!accounts.some(a => a.username === item.username && a.enabled)} onClick={() => onLogin(key)}>{item.title}</Button>)}</div></div>
  </section></main>;
}

createRoot(document.getElementById('root')).render(<App />);
