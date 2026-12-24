import React, { useEffect, useRef, useState } from 'react';
import { ChevronLeft, ChevronRight } from 'lucide-react';
import { dayOffset, initialDay, printDay } from './demo';
import { Button, IconButton, Modal, Paginated } from './ui';

const weekdays = ['Пн', 'Вт', 'Ср', 'Чт', 'Пт', 'Сб', 'Вс'];
const monday = date => dayOffset(date, -((new Date(date).getUTCDay() + 6) % 7));
const range = (size, fn) => Array.from({ length: size }, (_, i) => fn(i));
const minutes = time => time.split(':').reduce((hours, minute) => Number(hours) * 60 + Number(minute));
const monthOffset = (date, offset) => {
  const month = new Date(date);
  month.setUTCMonth(month.getUTCMonth() + offset, 1);
  return month.toISOString().slice(0, 10);
};

export function CalendarPicker({ day, today = initialDay, onPick, onClose }) {
  const [focusDate, setFocusDate] = useState(day);
  const grid = useRef(null);
  const month = focusDate.slice(0, 7) + '-01';
  const focusGrid = useRef(true);
  useEffect(() => {
    if (focusGrid.current) grid.current?.querySelector('[tabindex="0"]')?.focus();
    focusGrid.current = false;
  }, [focusDate]);
  const changeDate = (date, enterGrid = true) => {
    focusGrid.current = enterGrid;
    setFocusDate(date);
  };
  const keyDate = (event, date) => {
    const key = event.key;
    const offsets = { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -7, ArrowDown: 7 };
    let next;
    if (Object.hasOwn(offsets, key)) next = dayOffset(date, offsets[key]);
    else if (key === 'Home') next = monday(date);
    else if (key === 'End') next = dayOffset(monday(date), 6);
    else if (key === 'PageUp' || key === 'PageDown') next = monthOffset(date, key === 'PageUp' ? -1 : 1);
    else return;
    event.preventDefault();
    changeDate(next);
  };
  return <Modal title="Выберите дату" onClose={onClose}>
    <div className="calendar-toolbar"><IconButton icon={ChevronLeft} label="Предыдущий месяц" onClick={() => changeDate(monthOffset(month, -1), false)} />
      <strong id="calendar-month" aria-live="polite">{printDay(month, { month: 'long', year: 'numeric' })}</strong>
      <IconButton icon={ChevronRight} label="Следующий месяц" onClick={() => changeDate(monthOffset(month, 1), false)} /></div>
    <p className="sr-only" id="calendar-keyboard">Стрелки перемещают фокус. Enter выбирает дату. Page Up и Page Down меняют месяц.</p>
    <div className="month-grid" role="grid" ref={grid} aria-labelledby="calendar-month" aria-describedby="calendar-keyboard">
      <div role="row">{weekdays.map(name => <span role="columnheader" key={name}>{name}</span>)}</div>
      {range(6, week => <div role="row" key={week}>{range(7, offset => {
        const date = dayOffset(monday(month), week * 7 + offset);
        return <div role="gridcell" aria-selected={date === day} key={date}>
          <button type="button" aria-label={printDay(date, { day: 'numeric', month: 'long', year: 'numeric' })}
            tabIndex={date === focusDate ? 0 : -1} aria-current={date === today ? 'date' : undefined}
            className={date.slice(0, 7) !== month.slice(0, 7) ? 'outside' : ''}
            onKeyDown={event => keyDate(event, date)} onClick={() => onPick(date)}>{Number(date.slice(8))}</button>
        </div>;
      })}</div>)}
    </div>
    <Button onClick={() => onPick(today)}>Сегодня</Button>
  </Modal>;
}

export function WeekCalendar({ intervals, onInterval, today = initialDay }) {
  const [anchor, setAnchor] = useState(today);
  const [oneDay, setOneDay] = useState(false);
  const start = monday(anchor);
  const days = oneDay ? [anchor] : range(7, offset => dayOffset(start, offset));
  const visible = intervals.filter(interval => days.includes(interval.date));
  const firstHour = Math.min(8, ...visible.map(i => Math.floor(minutes(i.start) / 60)));
  const lastHour = Math.max(19, ...visible.map(i => Math.ceil(minutes(i.end) / 60)));
  const hours = lastHour - firstHour;
  return <section className="panel week-calendar" aria-label="Календарь доступности">
    <div className="calendar-toolbar week-toolbar">
      <div className="week-controls">
        <IconButton icon={ChevronLeft} label={oneDay ? 'Предыдущий день' : 'Предыдущая неделя'} onClick={() => setAnchor(dayOffset(anchor, oneDay ? -1 : -7))} />
        <strong>{printDay(days[0])}{!oneDay && ` — ${printDay(days[6])}`}</strong>
        <IconButton icon={ChevronRight} label={oneDay ? 'Следующий день' : 'Следующая неделя'} onClick={() => setAnchor(dayOffset(anchor, oneDay ? 1 : 7))} />
      </div>
      <div className="week-controls"><Button onClick={() => setAnchor(today)}>Сегодня</Button>
        <div className="segment well"><button type="button" aria-pressed={!oneDay} onClick={() => setOneDay(false)}>Неделя</button><button type="button" aria-pressed={oneDay} onClick={() => setOneDay(true)}>День</button></div>
      </div>
    </div>
    <div className="week-scroll" tabIndex={0} aria-label="Время и интервалы">
      <div className={`week-grid ${oneDay ? 'one-day' : ''}`} style={{ '--columns': days.length, '--hours': hours }}>
        <div className="time-column"><div className="day-head">Время</div>
          <div className="hour-track">{range(hours, index => <span key={index} style={{ top: `${index * 100 / hours}%` }}>{String(firstHour + index).padStart(2, '0')}:00</span>)}</div>
        </div>
        {days.map(date => <div key={date} className={`day-column ${date === today ? 'today' : ''}`}>
          <div className="day-head"><span>{printDay(date, { weekday: 'short' })}</span><b>{Number(date.slice(8))}</b></div>
          <div className="day-track">{visible.filter(i => i.date === date).map(interval => {
            const pos = { top: `${(minutes(interval.start) - firstHour * 60) * 100 / (hours * 60)}%`, height: `${(minutes(interval.end) - minutes(interval.start)) * 100 / (hours * 60)}%` };
            const text = `${interval.start}–${interval.end}`;
            return onInterval ? <button className="calendar-interval" key={interval.id} type="button" style={pos} title={`Изменить ${text}`}
              aria-label={`Изменить интервал ${printDay(date)}, ${text}`} onClick={() => onInterval(interval)}><b>{text}</b><span>Доступен</span></button> :
              <div className="calendar-interval" key={interval.id} style={pos} title={text}><b>{text}</b><span>Доступен</span></div>;
          })}</div>
        </div>)}
      </div>
    </div>
    {!visible.length ? <p className="calendar-empty muted">На этот период доступность не указана.</p> :
      <details className="calendar-list"><summary>Список интервалов</summary>
        <Paginated items={[...visible].sort((a, b) => `${a.date}${a.start}`.localeCompare(`${b.date}${b.start}`))}>{shown => <ul>{shown.map(interval =>
          <li key={interval.id}><span>{printDay(interval.date)} · {interval.start}–{interval.end}</span>
            {onInterval && <Button onClick={() => onInterval(interval)}>Изменить<span className="sr-only"> интервал {printDay(interval.date)} {interval.start}–{interval.end}</span></Button>}</li>)}</ul>}</Paginated>
      </details>}
  </section>;
}
