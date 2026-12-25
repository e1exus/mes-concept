import React, { useState } from 'react';
import { AlertCircle, Check, Clock3, FileText } from 'lucide-react';
import { availability, initialDay, labels } from './demo';
import { Button, Modal, Person } from './ui';
import { nextId } from './workflows';

const formNames = {
  order: ['Новый заказ', 'Создать заказ'], editOrder: ['Изменить заказ', 'Сохранить заказ'],
  work: ['Добавить работу', 'Добавить работу'], editWork: ['Изменить работу', 'Сохранить работу'],
  interval: ['Добавить интервал', 'Сохранить интервал'], editInterval: ['Изменить интервал', 'Сохранить интервал'],
  propose: ['Предложить сессию', 'Отправить предложение'], move: ['Перенести сессию', 'Перенести сессию'],
  result: ['Записать результат', 'Сохранить результат'],
};
const orderForms = ['order', 'editOrder'];
const workForms = ['work', 'editWork'];
const intervalForms = ['interval', 'editInterval'];
const scheduleForms = ['propose', 'move'];
const id = () => Date.now();
const hints = {
  source: 'Где получен заказ, например сайт или прямое обращение.', model: 'Название модели из заказа. После создания оно не меняется.',
  deadline: 'Дата, к которой нужно завершить работу или изготовить лодку.', description: 'Дополнительные детали для команды.',
  config: 'Укажите согласованные характеристики. Можно приложить документ.', title: 'Короткое название производственной работы.',
  stage: 'Укажите этап, к которому относится работа.', min: 'Сколько человек нужно для выполнения работы.',
  date: 'День, к которому относится интервал.', start: 'Время начала.', end: 'Время окончания. Оно должно быть позже начала.',
  reason: 'Напишите, почему нужно изменить срок или время.', text: 'Уточните, что сделали или почему не приступили.',
};

export function EditForm({ form, db, day, profile, onClose, onSave, useFailure, onFindOffer }) {
  const { type, entity, work, orderId } = form;
  const isOrder = orderForms.includes(type), isWork = workForms.includes(type);
  const isInterval = intervalForms.includes(type), isSchedule = scheduleForms.includes(type);
  const [values, setValues] = useState({
    source: '', model: '', config: '', deadline: '', description: '', title: '', stage: '', min: 2,
    date: day || initialDay, start: '15:15', end: '16:15', members: [profile.person],
    reason: '', resultType: 'finished', text: '',
    ...form.defaults, ...entity, ...(type === 'move' ? { reason: '' } : {}),
  });
  const [errors, setErrors] = useState({});
  const [step, setStep] = useState('form');
  const [busy, setBusy] = useState(false);
  const [uncertain, setUncertain] = useState(false);
  const [checked, setChecked] = useState(false);
  const [interrupted, setInterrupted] = useState(null);
  const [verificationError, setVerificationError] = useState(false);
  const [saveError, setSaveError] = useState('');
  const [changed, setChanged] = useState(false);
  const [title, submitLabel] = formNames[type];
  const set = (key, value) => {
    setChanged(true);
    setValues(current => ({ ...current, [key]: value }));
    setErrors(current => ({ ...current, [key]: '' }));
  };
  const makeField = (key, label, options = {}) => {
    const { inputType = 'text', multiline, ...inputProps } = options;
    const inputId = `field-${key}`;
    const common = {
      id: inputId, value: values[key], onChange: event => set(key, event.target.value),
      'aria-invalid': Boolean(errors[key]), 'aria-describedby': [`hint-${key}`, errors[key] && `error-${key}`].filter(Boolean).join(' '), ...inputProps,
    };
    return <label className="field" htmlFor={inputId}><span>{label}</span><small className="field-hint" id={`hint-${key}`}>{hints[key]}</small>
      {multiline ? <textarea rows={3} {...common} /> : <input type={inputType} {...common} />}
      {errors[key] && <small className="field-error" id={`error-${key}`}>{errors[key]}</small>}
    </label>;
  };
  const candidate = person => availability(db, person, values.date, values.start, values.end, type === 'move' ? entity.id : null);
  const validTime = values.date && values.start && values.end && values.end > values.start;
  const validate = () => {
    const e = {};
    if (isOrder) {
      if (!values.source.trim()) e.source = 'Укажите источник заказа.';
      if (!values.model.trim()) e.model = 'Укажите модель лодки.';
      if (!values.config.trim() && !values.filename) e.config = 'Добавьте текст конфигурации или файл.';
      if (!values.deadline) e.deadline = 'Укажите срок изготовления.';
      if (entity && values.deadline !== entity.deadline && !values.reason.trim()) e.reason = 'Объясните, почему изменился срок.';
      if (errors.file) e.file = errors.file;
    }
    if (isWork) {
      if (!values.title.trim()) e.title = 'Введите название работы.';
      if (!values.stage.trim()) e.stage = 'Выберите или укажите этап.';
      if (!Number.isInteger(Number(values.min)) || Number(values.min) < 1) e.min = 'Укажите целое число от 1.';
    }
    if (isSchedule || isInterval) {
      if (!values.date) e.date = 'Выберите дату.';
      if (!values.start) e.start = 'Укажите начало.';
      if (!values.end || values.end <= values.start) e.end = 'Окончание должно быть позже начала.';
    }
    if (isInterval && validTime && db.intervals.some(i => i.id !== entity?.id && i.person === profile.person &&
      i.date === values.date && i.start < values.end && i.end > values.start)) e.end = 'Интервал пересекается с сохранённой доступностью.';
    if (isSchedule) {
      if (values.members.length < work.min) e.members = `Выберите не менее ${work.min} участников.`;
      else if (validTime && values.members.some(candidate)) e.members = 'Проверьте доступность выбранных участников.';
      if (type === 'move' && !values.reason.trim()) e.reason = 'Укажите причину переноса.';
    }
    if (type === 'result' && values.resultType === 'worked' && !values.text.trim()) e.text = 'Кратко опишите выполненную работу.';
    setErrors(e);
    return Object.keys(e).length === 0;
  };
  const data = () => ({ ...values, orderId, id: entity?.id ?? (isSchedule ? nextId() : id()), min: Number(values.min) });
  const save = () => {
    setBusy(true);
    setSaveError('');
    const simulate = type === 'propose' && useFailure();
    const draft = data();
    window.setTimeout(async () => {
      try {
        if (simulate) {
          if (simulate === 'saved') await onSave(draft, true);
          setUncertain(true);
          setInterrupted(draft);
          setVerificationError(simulate === 'offline');
          setChecked(false);
          setStep('form');
        } else await onSave(draft);
      } catch {
        setStep('form');
        setSaveError('Не удалось сохранить данные. Введённые значения остались в форме.');
      } finally {
        setBusy(false);
      }
    }, simulate ? 950 : 320);
  };
  const verify = () => {
    setBusy(true);
    window.setTimeout(() => {
      if (verificationError) {
        setVerificationError(false);
        setSaveError('Не удалось проверить состояние. Повторите проверку, когда связь восстановится.');
      } else {
        setSaveError('');
        if (!onFindOffer(interrupted.id)) setChecked(true);
      }
      setBusy(false);
    }, 450);
  };
  const submit = event => {
    event.preventDefault();
    if (busy || (uncertain && !checked)) return;
    if (!validate()) {
      const current = event.currentTarget;
      requestAnimationFrame(() => current.querySelector('[aria-invalid="true"], .member-picker[aria-invalid="true"] input:enabled')?.focus());
      return;
    }
    if (type === 'move' || type === 'result') setStep('confirm');
    else save();
  };
  const close = () => {
    if (busy) return;
    if (step === 'confirm') setStep('form');
    else if (step === 'leave') setStep('form');
    else if (changed) setStep('leave');
    else onClose();
  };
  const stages = [...new Set(db.works.filter(w => w.orderId === orderId).map(w => w.stage))];
  return <Modal title={step === 'leave' ? 'Выйти из формы?' : step === 'confirm' ? (type === 'move' ? 'Подтвердить перенос?' : 'Сохранить общий результат?') : title} onClose={close} wide={step === 'form'}>
    {step === 'leave' ? <><p className="muted">Введённые изменения будут потеряны.</p><div className="dialog-actions"><Button onClick={onClose}>Выйти из формы</Button><Button kind="primary" onClick={() => setStep('form')}>Продолжить редактирование</Button></div></> :
      step === 'confirm' ? <><p className="muted">{type === 'move' ? 'Текущая сессия будет отменена. Участники получат новое предложение и должны будут снова подтвердить участие.' : 'Результат виден всем участникам. После сохранения изменить его нельзя.'}</p>
        <div className="dialog-actions"><Button disabled={busy} onClick={() => setStep('form')}>Вернуться</Button><Button kind="primary" disabled={busy} onClick={save}>{busy ? 'Сохраняем…' : submitLabel}</Button></div></> :
      <form className="edit-form" onSubmit={submit} noValidate>
        {isOrder && <>
          <div className="form-grid">{makeField('model', 'Модель лодки', { readOnly: Boolean(entity), placeholder: 'Например, Лодка М-5' })}{makeField('source', 'Источник заказа', { readOnly: Boolean(entity), placeholder: 'Например, Прямой заказ' })}</div>
          {makeField('deadline', 'Срок изготовления', { inputType: 'date' })}
          {entity && values.deadline !== entity.deadline && makeField('reason', 'Причина изменения срока')}
          {makeField('config', 'Конфигурация', { multiline: true, placeholder: 'Характеристики или приложение к заказу' })}
          <label className="field"><span>Документ конфигурации</span><small className="field-hint">Приложите файл с согласованными характеристиками, до 5 МБ.</small><input type="file" onChange={event => {
            const file = event.target.files[0];
            if (!file) return;
            if (file.size > 5_000_000) {
              setErrors(current => ({ ...current, file: 'Размер файла не должен превышать 5 МБ.' }));
              event.target.value = '';
              return;
            }
            set('file', file);
            set('filename', file.name);
            setErrors(current => ({ ...current, file: '', config: '' }));
          }} />{errors.file && <small className="field-error">{errors.file}</small>}</label>
          {values.filename && <div className="with-action"><span className="file-name"><FileText size={16} /> {values.filename}</span><Button kind="plain" onClick={() => { set('filename', ''); set('file', null); }}>Убрать файл</Button></div>}
          {makeField('description', 'Описание · необязательно', { multiline: true })}
        </>}
        {isWork && <>
          {makeField('title', 'Название работы')}
          {makeField('stage', 'Этап', { list: 'order-stages', placeholder: stages.length ? 'Выберите этап или введите новый' : 'Введите название нового этапа' })}
          <datalist id="order-stages">{stages.map(stage => <option key={stage} value={stage} />)}</datalist>
          <div className="form-grid">{makeField('min', 'Минимум участников', { inputType: 'number', min: 1 })}{makeField('deadline', 'Срок · необязательно', { inputType: 'date' })}</div>
          {makeField('description', 'Описание · необязательно', { multiline: true })}
        </>}
        {(isInterval || isSchedule) && <>
          {isSchedule && <p className="form-context"><Clock3 size={17} /> {work.title}{type === 'move' && ` · было ${entity.start}–${entity.end}`}</p>}
          <div className="form-grid time-fields">{makeField('date', 'Дата', { inputType: 'date' })}{makeField('start', 'Начало', { inputType: 'time' })}{makeField('end', 'Окончание', { inputType: 'time' })}</div>
        </>}
        {isSchedule && <>
          <fieldset className="member-picker" aria-invalid={Boolean(errors.members)} aria-describedby={errors.members ? "members-error" : undefined}><legend>Участники <small>{values.members.length} выбрано · минимум {work.min}</small></legend>
            <p className="field-hint">Выберите сотрудников на указанный интервал.</p><div className="people-scroll" tabIndex={0} aria-label="Доступные сотрудники">{db.people.map((name, person) => {
              const reason = validTime ? candidate(person) : 'Укажите время';
              const selected = values.members.includes(person);
              return <label className="pick-person" key={name}><Person person={person} /><span>{name}<small>{reason || 'Доступен'}</small></span>
                <input type="checkbox" checked={selected} disabled={!selected && Boolean(reason)} onChange={() => set('members', selected ? values.members.filter(p => p !== person) : [...values.members, person])} /></label>;
            })}</div>
            {errors.members && <small className="field-error" id="members-error" role="alert">{errors.members}</small>}
          </fieldset>
          {type === 'move' && makeField('reason', 'Причина переноса', { multiline: true })}
        </>}
        {type === 'result' && <>
          <fieldset className="result-picker"><legend>Общий результат</legend><p className="field-hint">Выберите, чем закончилась сессия.</p>{['worked', 'finished', 'untouched'].map(option =>
            <label key={option}><input type="radio" name="result" checked={values.resultType === option} onChange={() => { set('resultType', option); setErrors({}); }} />{labels[option]}</label>)}</fieldset>
          {makeField('text', { worked: 'Краткий отчёт', finished: 'Отчёт · необязательно', untouched: 'Причина · необязательно' }[values.resultType], { multiline: true })}
        </>}
        {saveError && <p className="callout amber" role="alert">{saveError}</p>}
        {uncertain && <div className="callout amber" role="status"><p><AlertCircle size={16} /> {checked ? 'Предложение не найдено. Проверьте форму и отправьте её снова.' : 'Ответ потерян. Проверьте состояние перед повторной отправкой.'}</p>
          {!checked && <Button disabled={busy} onClick={verify}>{busy ? 'Проверяем…' : 'Проверить состояние'}</Button>}
        </div>}
        <div className="dialog-actions"><Button disabled={busy} onClick={close}>Назад</Button>
          <Button type="submit" kind="primary" icon={Check} disabled={busy || (uncertain && !checked)}>{busy && !uncertain ? 'Отправляем…' : submitLabel}</Button></div>
      </form>}
  </Modal>;
}
