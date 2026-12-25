import { useState } from 'react';
import { ArrowLeft, ArrowRight, BookOpen, CalendarDays, Check, Clock3, ListTodo } from 'lucide-react';
import { Link } from 'react-router-dom';
import type { DeadlineItem, Lane, PlannerData } from '../../../entities/model';
import { deadlineText } from '../../../entities/deadline';
import { dateKey, errorText, formatDate, useLocale } from '../../../shared/locale';
import { Feedback, ListState, Press } from '../../../shared/ui';
import { deadlineDragType } from '../model/deadlineDrag';
import { DeadlineCard } from './DeadlineCard';
import css from './planner.module.css';

export function Kanban({ items, taskLink, onMove, updating }: {
  items: DeadlineItem[]; taskLink: (id: string) => string;
  onMove: (id: string, lane: Lane) => Promise<void>; updating: boolean;
}) {
  const { t } = useLocale();
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [dragOver, setDragOver] = useState<Lane>();
  const lanes = [
    { id: 'todo', label: t('to_do'), icon: ListTodo },
    { id: 'doing', label: t('in_progress'), icon: Clock3 },
    { id: 'done', label: t('submitted'), icon: Check },
  ] as const;
  const laneOf = (item: DeadlineItem) => item.progress?.closedAt ? 'done' : item.progress?.lane || 'todo';
  async function move(id: string, lane: Lane) {
    const item = items.find(row => row.id === id);
    if (!item || updating || laneOf(item) === lane) return;
    if (item.practiceId && (lane === 'done' || laneOf(item) === 'done')) {
      setError(t('submission_for_this_task_is_managed_through_its_queue'));
      return;
    }
    setError(''); setNotice('');
    try {
      await onMove(id, lane);
      setNotice(t('status_updated'));
    } catch (reason) { setError(errorText(reason, t)); }
  }
  return <section className={css.planner}>
    <h2>{t('kanban')}</h2>
    <Feedback text={error} error /><Feedback text={notice} />
    <div className={css.kanban}>
      {lanes.map(({ id, label, icon: Icon }) => {
        const cards = items.filter(item => laneOf(item) === id);
        return <section key={id} className={css.lane} data-over={dragOver === id}
          onDragOver={event => {
            if (updating || !event.dataTransfer.types.includes(deadlineDragType)) return;
            event.preventDefault();
            setDragOver(id);
          }}
          onDragLeave={event => { if (!event.currentTarget.contains(event.relatedTarget as Node | null)) setDragOver(undefined); }}
          onDrop={event => { event.preventDefault(); setDragOver(undefined); void move(event.dataTransfer.getData(deadlineDragType), id); }}>
          <h3><Icon size={18} />{label}<span>{cards.length}</span></h3>
          <ListState loading={false} retry={() => {}} empty={!cards.length}>
            <ul className={css.cards} onDragEnd={() => setDragOver(undefined)}>
              {cards.map(item => <DeadlineCard key={item.id} item={item} to={taskLink(item.id)}
                compact dragMode={updating ? undefined : 'kanban'} />)}
            </ul>
          </ListState>
        </section>;
      })}
    </div>
  </section>;
}

type EventItem = { id: string; date: string; text: string; type: 'deadline' | 'practice' | 'step'; link?: string; time?: string; room?: string };
export function Calendar({ data, month, day, onMonth, onDay, taskLink }: {
  data: PlannerData; month: string; day: string; onMonth: (month: string) => void; onDay: (day: string) => void; taskLink: (id: string) => string;
}) {
  const { lang, t } = useLocale();
  const today = dateKey(new Date());
  const monthKey = /^\d{4}-(0[1-9]|1[0-2])$/.test(month) ? month : today.slice(0, 7);
  const first = new Date(monthKey + '-01T12:00:00');
  const start = new Date(first);
  start.setDate(1 - (start.getDay() + 6) % 7);
  const events: EventItem[] = [
    ...data.items.map(item => ({ id: item.id, date: item.dueAt, type: 'deadline' as const, text: deadlineText(item, lang).title, link: taskLink(item.id) })),
    ...data.items.flatMap(item => item.steps.map(step => ({ id: step.id, date: step.plannedAt, type: 'step' as const, text: step.title, link: taskLink(item.id) }))),
    ...data.practices.map(item => ({ id: item.id, date: item.date, type: 'practice' as const, text: lang === 'en' ? item.titleEn || item.title : item.title, time: item.startsAt, room: item.room })),
  ];
  const byDay = new Map<string, EventItem[]>();
  events.forEach(event => byDay.set(event.date, [...(byDay.get(event.date) || []), event]));
  const selected = day.startsWith(monthKey) ? day : today.startsWith(monthKey) ? today : monthKey + '-01';
  const dateLabels = new Intl.DateTimeFormat(lang, { weekday: 'short' });
  const weekdays = Array.from({ length: 7 }, (_, index) => {
    const date = new Date(2026, 0, 5 + index, 12);
    return dateLabels.format(date);
  });
  const labels = { deadline: t('deadline'), practice: t('practice'), step: t('my_step') };
  const practiceIds = new Set(data.practices.filter(item => item.date === selected).map(item => item.id));
  const queued = data.items.filter(item => item.practiceId && practiceIds.has(item.practiceId));
  function moveMonth(amount: number) {
    const target = new Date(first);
    target.setMonth(target.getMonth() + amount);
    onMonth(dateKey(target).slice(0, 7));
  }
  return <section className={css.planner}>
    <div className={css.calendarHead}>
      <h2><CalendarDays size={21} /> {formatDate(first.toISOString(), lang, { month: 'long', year: 'numeric' })}</h2>
      <div>
        <Press aria-label={t('previous_month')} onClick={() => moveMonth(-1)}><ArrowLeft size={17} /></Press>
        <Press onClick={() => { onMonth(today.slice(0, 7)); }}>{t('today')}</Press>
        <Press aria-label={t('next_month')} onClick={() => moveMonth(1)}><ArrowRight size={17} /></Press>
      </div>
    </div>
    <table className={css.calendar} aria-label={t('deadlines_and_practice_calendar')}>
      <thead><tr>{weekdays.map(label => <th key={label} scope="col">{label}</th>)}</tr></thead>
      <tbody>{Array.from({ length: 6 }, (_, week) => {
        const monday = new Date(start);
        monday.setDate(start.getDate() + week * 7);
        return <tr key={dateKey(monday)}>{weekdays.map((_, weekday) => {
          const date = new Date(monday);
          date.setDate(monday.getDate() + weekday);
          const key = dateKey(date);
          const scheduled = byDay.get(key) || [];
          return <td key={key}><button type="button" aria-pressed={key === selected} aria-current={key === today ? 'date' : undefined}
            aria-label={formatDate(key, lang, { weekday: 'long', day: 'numeric', month: 'long' }) + (scheduled.length ? ': ' + scheduled.map(event => labels[event.type]).join(', ') : '')}
            data-outside={!key.startsWith(monthKey)} onClick={() => onDay(key)}>
            <time dateTime={key}>{date.getDate()}</time>
            <span className={css.dots} aria-hidden="true">{([...new Set(scheduled.map(item => item.type))]).map(type => <i key={type} data-kind={type} />)}</span>
          </button></td>;
        })}</tr>;
      })}</tbody>
    </table>
    <ul className={css.legend}>{Object.entries(labels).map(([id, label]) => <li key={id}><i data-kind={id} />{label}</li>)}</ul>
    <section className={css.agenda}>
      <h3><time dateTime={selected}>{formatDate(selected, lang, { day: 'numeric', month: 'long' })}</time></h3>
      <ListState loading={false} retry={() => {}} empty={!byDay.get(selected)?.length}>
        <ul className={css.events}>
          {byDay.get(selected)?.map(event => <li key={event.type + event.id}>
            <i data-kind={event.type} /><div>{event.link ? <Link to={event.link}>{event.text}</Link> : <strong>{event.text}</strong>}
              <small>{labels[event.type]}{event.time && <> · <time dateTime={event.time}>{event.time}</time> · {t('room')} {event.room}</>}</small></div>
          </li>)}
        </ul>
      </ListState>
      {!!queued.length && <ul className={css.events}>{queued.map(item => <li key={item.id}>
        <BookOpen size={16} /><Link to={taskLink(item.id)}>{t('queue')} · {deadlineText(item, lang).title}</Link>
      </li>)}</ul>}
    </section>
  </section>;
}
