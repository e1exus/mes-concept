import React from 'react';
import { ArrowRight, CalendarDays, Check, ChevronRight, FileText, History, Pencil, Plus } from 'lucide-react';
import { labels, printDay } from './demo';
import { Back, Badge, Button, Empty, PageTitle, Paginated, Person, SessionRow } from './ui';
import { WeekCalendar } from './calendar';
import { NotesPanel } from './records';

function OrderBadge({ order }) {
  return <Badge status={order.status}>{({ new: 'Не начат', active: 'Активен', cancelled: 'Отменён' })[order.status] || labels[order.status]}</Badge>;
}

export function Orders({ db, archive, setArchive, organizer, onAdd, onOpen }) {
  const orders = db.orders.filter(order => archive === ['completed', 'cancelled'].includes(order.status));
  return <>
    <PageTitle title="Заказы" actions={organizer && <Button kind="primary" icon={Plus} onClick={onAdd}>Новый заказ</Button>} />
    <div className="segment well standalone" aria-label="Список заказов">
      <button type="button" aria-pressed={!archive} onClick={() => setArchive(false)}>Открытые</button>
      <button type="button" aria-pressed={archive} onClick={() => setArchive(true)}>Архив</button>
    </div>
    <div className="record-list">
      <Paginated key={archive} items={orders}>{shown => shown.map(order => <button key={order.id} type="button" className="record panel order-record" onClick={() => onOpen(order.id)}>
        <span className="record-title"><strong>{order.model}</strong><small>Заказ №{order.id}</small></span>
        <OrderBadge order={order} />
        <span className="deadline"><small>Срок</small><strong>{printDay(order.deadline)}</strong></span>
        <ChevronRight className="order-chevron" size={17} aria-hidden="true" />
      </button>)}</Paginated>
      {!orders.length && <div className="panel"><Empty title={archive ? 'Архив пуст' : 'Открытых заказов нет'}>Здесь появятся {archive ? 'завершённые и отменённые' : 'зарегистрированные'} заказы.</Empty></div>}
    </div>
  </>;
}

export function OrderPage({ order, db, organizer, back, onWork, onEdit, onAdd, onAccept, onComplete, onArchive, onHistory, onCancel, onNote, onFeedback, onDownload }) {
  const works = db.works.filter(work => work.orderId === order.id);
  const closed = ['completed', 'cancelled'].includes(order.status);
  const ready = order.status === 'active' && works.length > 0 && works.every(work => ['done', 'cancelled'].includes(work.status));
  return <>
    <Back onClick={back} />
    <PageTitle title={order.model} actions={<><Button icon={History} onClick={onHistory}>История</Button>{organizer && !closed && <Button icon={Pencil} onClick={onEdit}>Изменить заказ</Button>}{organizer && !closed && <Button onClick={onCancel}>Отменить заказ</Button>}</>}><p className="muted">Заказ №{order.id}</p></PageTitle>
    <div className="record-grid">
      <div>
        {ready && <div className="panel content-panel next-step"><div><h2>{order.accepted ? 'Приёмка подтверждена' : 'Готов к передаче'}</h2><p>{order.accepted ? 'Можно завершить заказ.' : 'Все работы закрыты. Подтвердите приёмку после передачи лодки клиенту.'}</p></div>
          {organizer && <Button kind="primary" icon={Check} onClick={order.accepted ? onComplete : onAccept}>{order.accepted ? 'Завершить заказ' : 'Подтвердить приёмку'}</Button>}</div>}
        {closed && <div className="callout green with-action">{order.status === 'completed' ? 'Заказ завершён и хранится в архиве.' : `Заказ отменён.${order.reason ? ' ' + order.reason : ''}`}<Button onClick={onArchive}>Открыть архив</Button></div>}
        {!closed && <section className="panel content-panel">
          <div className="section-title"><h2>Работы</h2>{organizer && <Button icon={Plus} onClick={onAdd}>Добавить работу</Button>}</div>
          {!works.length && <Empty title="Работ пока нет">Добавьте первую работу, чтобы начать планирование.</Empty>}
          <Paginated items={works} size={5}>{shown => shown.map(work => <button key={work.id} type="button" className="record inner-record" onClick={() => onWork(work.id)}>
            <span className="record-title"><small>{work.stage}</small><strong>{work.title}</strong><small>Участников от {work.min}</small></span>
            <Badge status={work.status} /><ChevronRight size={17} />
          </button>)}</Paginated>
        </section>}
      </div>
      <section className="panel content-panel">
        <OrderBadge order={order} /><h2>Параметры заказа</h2>
        <dl><dt>Срок изготовления</dt><dd>{printDay(order.deadline)}</dd><dt>Источник</dt><dd>{order.source}</dd><dt>Конфигурация</dt><dd>{order.config || 'В приложенном документе'}</dd>
          {order.filename && <><dt>Документ</dt><dd><Button icon={FileText} onClick={onDownload}>Скачать {order.filename}</Button></dd></>}
          {order.description && <><dt>Описание</dt><dd>{order.description}</dd></>}
        </dl>
      </section>
    </div>
    <div className="record-grid supplemental">
      <NotesPanel notes={db.notes.filter(note => note.orderId === order.id && !note.workId)} onAdd={() => onNote()} onEdit={onNote} />
      <section className="panel content-panel"><h2>Отзыв клиента</h2>
        <p className={order.feedback ? '' : 'muted'}>{order.feedback || (order.status === 'completed' ? 'Можно запросить отзыв клиента.' : 'Отзыв пока не добавлен.')}</p>
        <div><Button icon={Pencil} onClick={onFeedback}>{order.feedback ? 'Изменить отзыв' : 'Добавить отзыв'}</Button></div>
      </section>
    </div>
  </>;
}

export function WorkPage({ work, db, organizer, back, onOrder, onSession, onPropose, onEdit, onHistory, canPlan, canSeeOrder, onCancel, onNote }) {
  const order = db.orders.find(o => o.id === work.orderId);
  const sessions = db.sessions.filter(s => s.workId === work.id).sort((a, b) => `${a.date}${a.start}`.localeCompare(`${b.date}${b.start}`));
  const open = !['done', 'cancelled'].includes(work.status) && !['completed', 'cancelled'].includes(order.status);
  return <>
    <Back onClick={back} />
    <PageTitle title={work.title} actions={<>{onHistory && <Button icon={History} onClick={onHistory}>История</Button>}{canPlan && open && <Button kind="primary" icon={Plus} onClick={onPropose}>Предложить сессию</Button>}{organizer && open && <Button onClick={onCancel}>Отменить работу</Button>}</>}>
      {canSeeOrder && <Button kind="plain" className="breadcrumb" onClick={onOrder}>Заказ №{order.id} · {order.model} <ChevronRight size={15} /></Button>}
    </PageTitle>
    <div className="record-grid">
      <section className="panel content-panel"><h2>Сессии</h2>
        <Paginated items={sessions}>{shown => [...new Set(shown.map(session => session.date))].map(date =>
          <section className="work-session" key={date}><h3>{printDay(date)}</h3>
            {shown.filter(session => session.date === date).map(session => <SessionRow key={session.id} session={session} db={db} showOrder={canSeeOrder} onClick={() => onSession(session.id)} />)}
          </section>)}</Paginated>
        {!sessions.length && <Empty title="Сессий пока нет" icon={CalendarDays}>Выберите время и участников, чтобы предложить сессию.</Empty>}
      </section>
      <section className="panel content-panel"><Badge status={work.status} /><h2>О работе</h2>{work.reason && <p className="callout amber">{work.reason}</p>}<dl><dt>Этап</dt><dd>{work.stage}</dd><dt>Минимум участников</dt><dd>{work.min}</dd>
        {work.deadline && <><dt>Срок</dt><dd>{printDay(work.deadline)}</dd></>}
        {work.description && <><dt>Описание</dt><dd>{work.description}</dd></>}
      </dl>{organizer && open && <Button icon={Pencil} onClick={onEdit}>Изменить работу</Button>}</section>
    </div>
    <div className="supplemental"><NotesPanel notes={db.notes.filter(note => note.workId === work.id)} onAdd={() => onNote()} onEdit={onNote} /></div>
  </>;
}

export function Notices({ notices, onRead }) {
  return <>
    <PageTitle title="Уведомления" actions={notices.some(notice => !notice.read) && <Button onClick={() => onRead()}>Отметить все прочитанными</Button>} />
    <div className="record-list">
      {!notices.length && <div className="panel"><Empty title="Уведомлений пока нет">Приглашения и изменения сессий появятся здесь.</Empty></div>}
      <Paginated items={notices}>{shown => shown.map(notice => <article className="record panel notice" key={notice.id}>
        <div className="record-title"><strong>{notice.title}</strong><small>{notice.text}</small></div>
        {notice.read ? <small className="muted">Прочитано</small> : <Button kind="plain" onClick={() => onRead(notice.id)}>Отметить прочитанным<span className="sr-only"> «{notice.title}»</span></Button>}
      </article>)}</Paginated>
    </div>
  </>;
}

export function AvailabilityPage({ db, person, own, outcome, back, onAdd, onInterval, onSession, onAlternative, today }) {
  const intervals = db.intervals.filter(i => i.person === person);
  return <>
    {!own && <Back onClick={back} />}
    <PageTitle title={own ? 'Моя доступность' : db.people[person]} actions={own && <Button kind="primary" icon={Plus} onClick={onAdd}>Добавить интервал</Button>}>
      {!own && <div className="profile-summary"><Person person={person} /><p className="muted">Профиль сотрудника · Доступность</p></div>}
    </PageTitle>
    {outcome && <section className="panel content-panel outcome"><div className="section-title"><h2>{outcome.removed ? 'Интервал удалён' : 'Доступность сохранена'}</h2><Check size={20} /></div>
      {!outcome.affected.length && <p className="muted">Запланированные сессии не затронуты.</p>}
      <Paginated items={outcome.affected}>{shown => shown.map(({ sessionId, alternatives, alternativesFailed }) => {
        const session = db.sessions.find(s => s.id === sessionId);
        const work = db.works.find(w => w.id === session.workId);
        return <div key={sessionId} className="impact"><div className="section-title"><strong>{work.title}</strong><Badge status={session.status} /></div>
          {session.status === 'cancelled' && (alternativesFailed ? <p>Не удалось проверить варианты времени. Интервал сохранён.</p> :
            alternatives.length ? <ul className="alternative-slots">{alternatives.map(slot => <li key={slot.text}>{onAlternative ?
              <Button onClick={() => onAlternative(session, slot)}>{slot.text}</Button> : slot.text}</li>)}</ul> : <p>Подходящего времени не найдено.</p>)}
          <Button kind="plain" icon={ArrowRight} onClick={() => onSession(sessionId)}>Открыть сессию</Button>
        </div>;
      })}</Paginated>
    </section>}
    <WeekCalendar key={person} intervals={intervals} today={today} onInterval={own ? onInterval : undefined} />
  </>;
}

export function Employees({ db, onOpen, onAdd }) {
  return <><PageTitle title="Сотрудники" actions={onAdd && <Button kind="primary" icon={Plus} onClick={onAdd}>Добавить сотрудника</Button>} />
    <div className="record-list"><Paginated items={db.people}>{shown => shown.map(name => {
      const person = db.people.indexOf(name);
      return <button className="record panel" key={person} onClick={() => onOpen(person)}>
        <Person person={person} /><span className="record-title"><strong>{name}</strong><small>Профиль и доступность</small></span><ChevronRight size={17} />
      </button>;
    })}</Paginated></div></>;
}

export function HistoryPage({ events, title, back, extended, setExtended, onWork }) {
  return <>{back && <Back onClick={back} />}<PageTitle title={title} actions={setExtended && <Button aria-pressed={extended} onClick={() => setExtended(!extended)}>{extended ? 'Производственная история' : 'Расширенная история'}</Button>} />
    <div className="record-list"><Paginated items={events}>{shown => shown.map(event => <article className="record panel" key={event.id}>
      <div className="record-title"><strong>{event.title}</strong><small>{event.context}</small>{event.detail && <p>{event.detail}</p>}
      {event.changes?.length > 0 && <dl className="history-changes">{event.changes.map(change => <React.Fragment key={change.label}>
        <dt>{change.label}</dt><dd><span>Было: {change.before === '' ? '—' : change.before}</span><span>Стало: {change.after === '' ? '—' : change.after}</span></dd>
      </React.Fragment>)}</dl>}
      {onWork && event.workId && <Button kind="plain" onClick={() => onWork(event.workId)}>Открыть работу</Button>}</div>
      <small className="muted history-meta">{event.when}<br />{event.author}</small>
    </article>)}</Paginated>
    {!events.length && <div className="panel"><Empty title="Событий пока нет">Изменения появятся здесь после сохранения.</Empty></div>}</div>
  </>;
}
