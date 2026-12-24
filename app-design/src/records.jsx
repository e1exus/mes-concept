import React, { useState } from 'react';
import { Pencil, Plus } from 'lucide-react';
import { Button, Modal, Paginated } from './ui';

const types = ['Производство', 'Качество', 'Клиент', 'Другое'];
const scopes = {
  order: ['Отменить заказ', 'Незавершённые работы и их будущие сессии будут отменены. Завершённые работы и результаты сохранятся.'],
  work: ['Отменить работу', 'Будущие сессии этой работы будут отменены. Сохранённые результаты останутся в истории.'],
  session: ['Отменить сессию', 'Участники получат уведомление. Работа и другие сессии сохранятся.'],
};

export function RecordForm({ record, onClose, onSave }) {
  const { type, kind, item } = record;
  const [values, setValues] = useState({ title: item?.title || '', category: item?.category || types[0], text: item?.text || '' });
  const [error, setError] = useState({});
  const change = (key, value) => {
    setValues(current => ({ ...current, [key]: value }));
    setError(current => ({ ...current, [key]: '' }));
  };
  const cancel = type === 'cancel';
  const [title, description] = cancel ? scopes[kind] : type === 'note' ?
    [item ? 'Изменить заметку' : 'Добавить заметку', 'Запись будет видна в карточке и истории.'] : type === 'feedback' ?
      ['Отзыв клиента', 'Зафиксируйте комментарий клиента после разговора. Поле можно очистить.'] :
      ['Добавить комментарий', 'Комментарий дополнит сохранённый результат сессии.'];
  return <Modal title={title} onClose={onClose}>
    <p className="muted">{description}</p>
    <form className="edit-form" onSubmit={event => {
      event.preventDefault();
      const next = Object.fromEntries(Object.entries(values).map(([key, value]) => [key, value.trim()]));
      const errors = {};
      if (type === 'note' && !next.title) errors.title = 'Укажите название.';
      if (type !== 'feedback' && !next.text) errors.text = cancel ? 'Укажите причину.' : 'Введите текст.';
      if (Object.keys(errors).length) {
        setError(errors);
        const first = Object.keys(errors)[0];
        event.currentTarget.elements.namedItem(first)?.focus();
        return;
      }
      onSave(next);
    }}>
      {type === 'note' && <>
        <label className="field">Тип заметки<small className="field-hint">Выберите тему записи.</small>
          <select value={values.category} onChange={event => change('category', event.target.value)}>
            {types.map(category => <option key={category}>{category}</option>)}
          </select>
        </label>
        <label className="field">Название<small className="field-hint" id="record-title-hint">Коротко назовите заметку.</small>
          <input name="title" value={values.title} onChange={event => change('title', event.target.value)} maxLength={200}
            aria-invalid={Boolean(error.title)} aria-describedby={error.title ? 'record-title-hint record-title-error' : 'record-title-hint'} />
          {error.title && <small id="record-title-error" className="field-error" role="alert">{error.title}</small>}
        </label>
      </>}
      <label className="field">{cancel ? 'Причина отмены' : type === 'feedback' ? 'Текст отзыва' : type === 'note' ? 'Содержание' : 'Комментарий'}
        <small className="field-hint" id="record-text-hint">{cancel ? 'Укажите причину для участников и журнала.' : 'Опишите детали своими словами.'}</small>
        <textarea name="text" rows={4} value={values.text} onChange={event => change('text', event.target.value)} maxLength={4000}
          aria-invalid={Boolean(error.text)} aria-describedby={error.text ? 'record-text-hint record-text-error' : 'record-text-hint'} />
        {error.text && <small id="record-text-error" className="field-error" role="alert">{error.text}</small>}
      </label>
      <div className="dialog-actions"><Button onClick={onClose}>Назад</Button>
        <Button type="submit" kind={cancel ? 'danger' : 'primary'}>{cancel ? title : 'Сохранить'}</Button></div>
    </form>
  </Modal>;
}

export function NotesPanel({ notes, onAdd, onEdit }) {
  return <section className="panel content-panel">
    <div className="section-title"><h2>Заметки</h2><Button icon={Plus} onClick={onAdd}>Добавить заметку</Button></div>
    {!notes.length && <p className="muted">Здесь можно сохранить наблюдения, замечания и решения.</p>}
    <Paginated items={notes} size={4}>{shown => shown.map(note => <article className="text-record" key={note.id}>
      <div className="section-title"><div><small className="muted">{note.category}</small><h3>{note.title}</h3></div>
        <Button icon={Pencil} onClick={() => onEdit(note)}>Изменить заметку<span className="sr-only"> «{note.title}»</span></Button></div>
      <p>{note.text}</p><small className="muted">{note.author}</small>
    </article>)}</Paginated>
  </section>;
}
