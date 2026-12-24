import React, { useState } from 'react';
import { Pencil, Plus } from 'lucide-react';
import { Badge, Button, IconButton, Modal, PageTitle, Paginated } from './ui';

export function Accounts({ db, username, onAdd, onEdit }) {
  return <><PageTitle title="Учётные записи" actions={<Button kind="primary" icon={Plus} onClick={onAdd}>Создать аккаунт</Button>} />
    <div className="record-list"><Paginated items={db.accounts}>{shown => shown.map(account => <article key={account.username} className="panel record">
      <div className="record-title"><strong>{account.username}</strong><small>{account.role === 'ADMIN' ? 'Администратор' : db.people[account.person] || 'Участник без привязки'}</small>
        <small>{[account.manageOrders && 'Управление заказами', account.plan && 'Планирование'].filter(Boolean).join(' · ')}</small></div>
      <Badge status={account.enabled ? 'agreed' : 'cancelled'}>{account.enabled ? 'Активен' : 'Отключён'}</Badge>
      {account.username !== username && <IconButton icon={Pencil} label={`Изменить аккаунт ${account.username}`} onClick={() => onEdit(account)} />}
    </article>)}</Paginated></div>
  </>;
}

export function AdminForm({ type, account, db, close, save }) {
  const [values, setValues] = useState(account || { username: '', password: '', person: '', role: 'PARTICIPANT', manageOrders: false, plan: false, enabled: true });
  const [error, setError] = useState({});
  const [busy, setBusy] = useState(false);
  const set = (key, value) => { setValues(v => ({ ...v, [key]: value })); setError(current => ({ ...current, [key]: '', save: '' })); };
  const employee = type === 'employee';
  return <Modal title={employee ? 'Добавить сотрудника' : account ? 'Изменить аккаунт' : 'Создать аккаунт'} onClose={close}>
    <form className="edit-form" onSubmit={async event => {
      event.preventDefault();
      if (busy) return;
      const errors = {};
      const username = values.username.trim();
      if (employee && (!username || db.people.includes(username))) errors.username = 'Укажите новое имя сотрудника.';
      if (!employee && !account) {
        if (!/^[a-zA-Z0-9._-]{1,80}$/.test(username) || db.accounts.some(a => a.username === username) || ['guest', 'organizer', 'worker'].includes(username)) errors.username = 'Укажите свободный логин из латинских букв, цифр, точки, дефиса или подчёркивания.';
        if (values.password.length < 8) errors.password = 'Введите пароль от 8 символов.';
      }
      if (!employee && values.person !== '' && values.person != null && db.accounts.some(a => a.username !== values.username && a.person === Number(values.person))) errors.person = 'Этот сотрудник уже связан с аккаунтом.';
      if (Object.keys(errors).length) {
        setError(errors);
        event.currentTarget.elements.namedItem(Object.keys(errors)[0])?.focus();
        return;
      }
      setBusy(true);
      try { await save({ ...values, username }); }
      catch { setError({ save: 'Не удалось сохранить изменения.' }); }
      finally { setBusy(false); }
    }}>
      <label className="field">{employee ? 'Имя сотрудника' : 'Логин'}<small>{employee ? 'Имя и фамилия для расписания и подбора участников.' : 'Уникальное имя для входа в систему.'}</small><input name="username" aria-invalid={Boolean(error.username)} aria-describedby={error.username ? "admin-username-error" : undefined} value={values.username} readOnly={Boolean(account)} onChange={event => set('username', event.target.value)} />{error.username && <small id="admin-username-error" className="field-error">{error.username}</small>}</label>
      {!employee && <>
        {!account && <label className="field">Временный пароль<small>Минимум 8 символов. Передайте его владельцу аккаунта.</small><input name="password" aria-invalid={Boolean(error.password)} aria-describedby={error.password ? "admin-password-error" : undefined} type="password" value={values.password} onChange={event => set('password', event.target.value)} />{error.password && <small id="admin-password-error" className="field-error">{error.password}</small>}</label>}
        <label className="field">Сотрудник<small>Связь с сотрудником нужна для доступности и участия в сессиях.</small>
          <select name="person" aria-invalid={Boolean(error.person)} aria-describedby={error.person ? "admin-person-error" : undefined} value={values.person ?? ''} onChange={event => set('person', event.target.value)}><option value="">Без привязки</option>{db.people.map((name, person) => <option value={person} key={person}>{name}</option>)}</select>{error.person && <small id="admin-person-error" className="field-error">{error.person}</small>}</label>
        <label className="field">Роль<small>Администратор управляет сотрудниками и аккаунтами.</small>
          <select value={values.role} onChange={event => set('role', event.target.value)}><option value="PARTICIPANT">Участник</option><option value="ADMIN">Администратор</option></select></label>
        <div className="admin-options">{[['manageOrders', 'Управлять заказами', 'Создание и изменение заказов и работ.'], ['plan', 'Планировать сессии', 'Предложения и перенос сессий при наличии привязки.'], ['enabled', 'Доступ включён', 'Отключённый аккаунт не может войти.']].map(([key, title, hint]) =>
          <label key={key}><input type="checkbox" checked={values[key]} onChange={event => set(key, event.target.checked)} /><span>{title}<small>{hint}</small></span></label>)}</div>
      </>}
      {error.save && <p role="alert" className="field-error">{error.save}</p>}
      <div className="dialog-actions"><Button onClick={close}>Назад</Button><Button type="submit" kind="primary" disabled={busy}>{busy ? 'Сохраняем…' : 'Сохранить'}</Button></div>
    </form>
  </Modal>;
}
