import React, { createContext, useContext, useLayoutEffect, useRef, useState } from 'react';
import { ArrowLeft, ArrowRight, CalendarDays, Check, ChevronDown, ChevronLeft, ChevronRight, Clock3, Inbox, Users, X } from 'lucide-react';
import { dayOffset, hasEnded, initialDay, labels, people, printDay } from './demo';

export const Directory = createContext({ people, avatars: {} });

export function Paginated({ items, size = 6, children }) {
  const [page, setPage] = useState(0);
  const count = Math.ceil(items.length / size);
  const current = Math.min(page, Math.max(0, count - 1));
  return <>{children(items.slice(current * size, (current + 1) * size))}
    {count > 1 && <div className="pagination" aria-label="Страницы списка">
      <IconButton icon={ChevronLeft} label="Предыдущая страница" disabled={!current} onClick={() => setPage(current - 1)} />
      <span aria-live="polite">{current + 1} из {count}</span>
      <IconButton icon={ChevronRight} label="Следующая страница" disabled={current + 1 === count} onClick={() => setPage(current + 1)} />
    </div>}
  </>;
}

export function Button({ icon: Icon, children, kind = 'soft', className = '', ...props }) {
  return <button type="button" className={`button ${kind} ${className}`} {...props}>
    {Icon && <Icon size={17} aria-hidden="true" />}{children}
  </button>;
}

export function IconButton({ icon, label, ...props }) {
  return <Button icon={icon} aria-label={label} title={label} {...props} className="icon-button" />;
}

export function Badge({ status, children }) {
  return <span className={`badge ${status}`}>{children || labels[status]}</span>;
}

export function PageTitle({ title, children, actions }) {
  return <header className="page-title"><div>{children}<h1>{title}</h1></div>{actions && <div className="page-actions">{actions}</div>}</header>;
}

export function Back({ onClick, children = 'Назад' }) {
  return <Button icon={ArrowLeft} kind="plain" className="back" onClick={onClick}>{children}</Button>;
}

export function Person({ person, className = '' }) {
  const directory = useContext(Directory);
  const name = directory.people[person] || 'Администратор';
  const photo = directory.avatars[person];
  return <span className={`avatar avatar-${person} ${className}`} title={name} aria-label={name}>
    {photo ? <img src={photo} alt="" /> : name.split(' ').slice(0, 2).map(part => part[0]).join('')}
  </span>;
}

export function Empty({ title, children, action, icon: Icon = Inbox }) {
  return <div className="empty"><span className="empty-icon"><Icon size={23} /></span><strong>{title}</strong>{children && <p>{children}</p>}{action}</div>;
}

export function Modal({ title, children, onClose, wide = false }) {
  const ref = useRef(null);
  useLayoutEffect(() => {
    const trigger = document.activeElement;
    const dialog = ref.current;
    dialog.showModal();
    return () => {
      dialog.close();
      if (trigger instanceof HTMLElement && trigger.isConnected) trigger.focus({ preventScroll: true });
    };
  }, []);
  return <dialog ref={ref} className={wide ? 'wide' : ''} onCancel={event => { event.preventDefault(); onClose(); }}
    onClick={event => { if (event.target === event.currentTarget) onClose(); }} aria-labelledby="modal-title">
    <article className="dialog-content">
      <header className="dialog-head"><h2 id="modal-title">{title}</h2><IconButton icon={X} label="Закрыть" onClick={onClose} /></header>
      {children}
    </article>
  </dialog>;
}

export function SessionRow({ session, db, selected, onClick, showOrder = true }) {
  const work = db.works.find(w => w.id === session.workId);
  const order = db.orders.find(o => o.id === work.orderId);
  return <button type="button" className={`session-row ${selected ? 'selected' : ''}`} aria-expanded={selected} onClick={onClick}>
    <span className="row-time"><b>{session.start}</b><span>{session.end}</span></span>
    <span className="row-work"><strong>{work.title}</strong>{showOrder && <span>Заказ №{order.id} · {order.model}</span>}<Badge status={session.status} /></span>
    <span className="row-tail"><span className="avatar-stack">{session.members.map(person => <Person key={person} person={person} />)}</span><ChevronRight size={17} aria-hidden="true" /></span>
  </button>;
}

export function SessionDetail({ session, db, canManage, canPlan, profile, onClose, onWork, onAction, onRespond, onPerson, onCancel, onComment, full }) {
  const work = db.works.find(w => w.id === session.workId);
  const order = db.orders.find(o => o.id === work.orderId);
  const openWork = !['done', 'cancelled'].includes(work.status) && !['completed', 'cancelled'].includes(order.status);
  const invited = openWork && session.status === 'proposed' && session.members.includes(profile.person) && !session.accepted.includes(profile.person);
  const mayReport = openWork && session.status === 'agreed' && session.accepted.includes(profile.person) && hasEnded(session, db.now) && !session.result;
  return <aside className={`session-detail ${full ? 'full-detail' : 'panel'}`} aria-label="Детали сессии">
    {full && <Back onClick={onClose} />}
    <div className="session-heading">
      <div><Badge status={session.status} />{full ? <h1>{work.title}</h1> : <h2>{work.title}</h2>}
        {canManage && <p className="muted order-line">Заказ №{order.id} · {order.model}</p>}</div>
      {!full && <IconButton icon={X} label="Закрыть карточку сессии" onClick={onClose} />}
    </div>
    <div className="session-sections">
      <section className="detail-block">
        <h3>Расписание</h3>
        <div className="detail-schedule well">
          <div><CalendarDays size={17} /><span><small>Дата</small><strong>{printDay(session.date)}</strong></span></div>
          <div><Clock3 size={17} /><span><small>Время</small><strong>{session.start}–{session.end}</strong></span></div>
        </div>
        {session.reason && <p className="callout amber">{session.reason}</p>}
      </section>
      <section className="detail-block detail-people">
        <h3>Участники <span>{session.members.length}</span></h3>
        <div className="people-scroll" tabIndex={0} aria-label="Список участников">
          {session.members.map(person => <div className="detail-person" key={person}><Person person={person} />
            {onPerson ? <button className="person-link" onClick={() => onPerson(person)}>{db.people[person]}</button> : <span>{db.people[person]}</span>}
            {session.accepted.includes(person) ? <span className="answer good"><Check size={14} /> Подтверждено</span> : <span className="answer">Ждём ответ</span>}</div>)}
        </div>
      </section>
      {session.result && <section className="detail-block result-summary">
        <h3>Результат</h3><div className="callout green"><strong>{labels[session.result.type]}</strong><p>{session.result.text || 'Результат сохранён'}</p><small>{db.people[session.result.person]} · {session.result.time}</small></div>
        <Paginated items={session.result.comments || []} size={3}>{shown => shown.map(comment => <article className="text-record" key={comment.id}><strong>{db.people[comment.person]}</strong><p>{comment.text}</p></article>)}</Paginated>
        {session.accepted.includes(profile.person) && session.result.person !== profile.person && <Button onClick={onComment}>Добавить комментарий</Button>}
      </section>}
    </div>
    <div className="session-actions">
      {invited && <><Button kind="primary" onClick={() => onRespond(true)}>Принять приглашение</Button><Button onClick={() => onRespond(false)}>Отказаться</Button></>}
      {mayReport && <Button kind="primary" onClick={() => onAction('result')}>Записать результат</Button>}
      <Button kind={invited || mayReport ? 'soft' : 'primary'} onClick={() => onWork(work.id)}>Открыть работу</Button>
      {onCancel && session.status !== 'cancelled' && !session.result && <Button kind="plain" onClick={onCancel}>Отменить сессию</Button>}
      {canPlan && openWork && !session.result && <Button kind="plain" onClick={() => onAction(session.status === 'cancelled' ? 'propose' : 'move')}>
        {session.status === 'cancelled' ? 'Предложить новое время' : 'Перенести сессию'}
      </Button>}
    </div>
  </aside>;
}

export function Planning({ db, mode, setMode, day, setDay, filter, setFilter, profile, onOpen, selected, detail, onPickDay, loadState, retry, clearFilter, showOrder, today }) {
  const visible = db.sessions.filter(s => s.date === day && s.status !== 'cancelled' &&
    (mode === 'mine' ? s.members.includes(profile.person) : filter === 'all' || s.members.includes(Number(filter))))
    .sort((a, b) => a.start.localeCompare(b.start));
  const agreed = visible.filter(s => s.status === 'agreed');
  const proposed = visible.filter(s => s.status === 'proposed');
  return <>
    <PageTitle title={mode === 'team' ? 'План производства' : 'Мой план'}>
      <div className="date-caption"><CalendarDays size={15} /> <span>{printDay(day, { weekday: 'long', day: 'numeric', month: 'long' })}</span></div>
    </PageTitle>
    <div className="tools panel">
      <div className="date-controls">
        <IconButton icon={ChevronLeft} label="Предыдущий день" onClick={() => setDay(dayOffset(day, -1))} />
        <Button icon={CalendarDays} className="day-button" aria-label="Выбрать дату" onClick={onPickDay}>{day === today ? 'Сегодня' : printDay(day, { day: 'numeric', month: 'short' })}</Button>
        <IconButton icon={ChevronRight} label="Следующий день" onClick={() => setDay(dayOffset(day, 1))} />
      </div>
      <div className="plan-controls">
        {profile.person != null && <div className="plan-switch segment well" aria-label="Вид плана">
          <button type="button" aria-pressed={mode === 'team'} onClick={() => setMode('team')}><span>Общий</span><span className="mode-word"> план</span></button>
          <button type="button" aria-pressed={mode === 'mine'} onClick={() => setMode('mine')}><span>Мой</span><span className="mode-word"> план</span></button>
        </div>}
        {mode === 'team' && <label className="select-control"><Users size={15} /><select aria-label="Фильтр по сотруднику" value={filter} onChange={event => setFilter(event.target.value)}><option value="all">Все сотрудники</option>{db.people.map((name, person) => <option value={person} key={person}>{name}</option>)}</select><span className="mobile-filter-value" aria-hidden="true">{filter === 'all' ? 'Все' : db.people[Number(filter)]?.trim().split(/\s+/).slice(-1)[0]}</span><ChevronDown size={14} /></label>}
      </div>
    </div>
    <div className="plan-grid">
      <section className="plan-main" aria-label="Расписание">
        {loadState === 'loading' && <div className="callout" role="status">Обновляем план…</div>}
        {loadState === 'error' && <div className="callout amber with-action" role="status">Не удалось обновить план. Показаны последние данные.<Button onClick={retry}>Повторить загрузку</Button></div>}
        {!visible.length && <div className="panel"><Empty title="На этот день сессий нет" icon={CalendarDays}
          action={filter !== 'all' && mode === 'team' ? <Button onClick={clearFilter}>Сбросить фильтр</Button> : <Button icon={ArrowRight} onClick={() => setDay(dayOffset(day, 1))}>Следующий день</Button>}>
            Выберите другую дату или измените фильтр.
        </Empty></div>}
        {[['Согласованные сессии', 'agreed', agreed], ['Ожидают согласия', 'proposed', proposed]].map(([title, status, items]) => items.length > 0 &&
          <section className="session-group" key={status}>
            <div className="group-title"><h2>{title}</h2><span className="group-count">{items.length}</span></div>
            <Paginated key={`${day}-${mode}-${filter}-${status}`} items={items}>{shown => <div className="schedule-list">{shown.map(session => <SessionRow key={session.id} session={session} db={db} selected={selected === session.id} showOrder={showOrder} onClick={() => onOpen(session.id)} />)}</div>}</Paginated>
          </section>)}
        </section>
      {detail || <aside className="panel detail-placeholder"><Empty title="Выберите сессию" icon={CalendarDays}>Здесь появятся время, состав и доступные действия.</Empty></aside>}
    </div>
  </>;
}
