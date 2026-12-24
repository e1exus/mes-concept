import { useState, type SubmitEvent } from 'react';
import { Checkbox, Drawer, Modal, NativeSelect, NumberInput, Textarea, TextInput } from '@mantine/core';
import { Check, Pencil, Plus, Split, Trash2 } from 'lucide-react';
import type { DeadlineItem, Draft, Locale, Practice, StepDraft } from '../../../entities/model';
import { errorText, formatDate, useLocale } from '../../../shared/locale';
import { Feedback, Press } from '../../../shared/ui';
import { deadlineText, TreatNutrition } from '../../../entities/deadline';
import { deadlinesApi } from '../../../entities/deadline';
import css from '../../../shared/ui/form.module.css';

export function DeadlineForm({ board, item, practices, onSaved }: { board: string; item?: DeadlineItem; practices: Practice[]; onSaved: () => void }) {
  const { t, lang } = useLocale();
  const [practiceId, setPracticeId] = useState(item?.practiceId || '');
  const [due, setDue] = useState(item?.dueAt || '');
  const practice = practices.find(row => row.id === practiceId);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  async function save(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    setBusy(true); setError('');
    const form = Object.fromEntries(new FormData(event.currentTarget)) as Draft;
    try {
      await deadlinesApi.save(board, { ...form, dueAt: practice?.date || due, practiceId }, item?.id);
      onSaved();
    } catch (reason) { setError(errorText(reason, t)); }
    finally { setBusy(false); }
  }
  return <form className={css.form} onSubmit={save}>
    <fieldset><legend>{t('task_details')}</legend>
      <TextInput name="title" label={t('title')} defaultValue={item?.title} minLength={3} maxLength={80} required />
      <Textarea name="description" label={t('description_and_requirements')} defaultValue={item?.description} minLength={5} maxLength={2000} minRows={4} autosize required />
      {practices.length > 0 && <NativeSelect name="practiceId" label={t('submission_practice')} value={practiceId} onChange={event => setPracticeId(event.currentTarget.value)}
        data={[{ value: '', label: t('no_practice') }, ...practices.map(row => ({ value: row.id, label: formatDate(row.date, lang) + ' · ' + row.startsAt + ' · ' + (lang === 'en' ? row.titleEn || row.title : row.title) }))]} />}
      <TextInput name="dueAt" type="date" label={t('due_date')} value={practice?.date || due} readOnly={Boolean(practice)} onChange={event => setDue(event.currentTarget.value)} required />
    </fieldset>
    <Feedback text={error} error />
    <Press type="submit" disabled={busy}>{item ? t('save_changes') : t('create_deadline')}</Press>
  </form>;
}

function temporaryStepId() {
  const values = crypto.getRandomValues(new Uint32Array(4));
  return 'step-' + Array.from(values, value => value.toString(16).padStart(8, '0')).join('');
}

function StepEditor({ board, item, onChange, onSubmitted }: {
  board: string; item: DeadlineItem; onChange: () => void; onSubmitted: () => void;
}) {
  const { t, lang } = useLocale();
  const [draft, setDraft] = useState<StepDraft[]>();
  const steps = draft ?? item.steps;
  const [days, setDays] = useState<number | string>(3);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  async function act(run: () => Promise<void>) {
    setBusy(true); setError(''); setNotice('');
    try { await run(); }
    catch (reason) { setError(errorText(reason, t)); }
    finally { setBusy(false); }
  }
  function changeStep(id: string, patch: Partial<StepDraft>) {
    setDraft(steps.map(step => step.id === id ? { ...step, ...patch } : step));
  }
  async function save(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    await act(async () => {
      await deadlinesApi.progress(board, item.id, { steps });
      setDraft(undefined);
      setNotice(t('plan_saved'));
      onChange();
    });
  }
  const done = Boolean(item.progress?.closedAt);
  return <section className={css.section}>
    <h3>{t('my_plan')}</h3>
    <div className={css.actions}>
      <NumberInput label={t('days_to_work')} value={days} onChange={setDays} min={1} max={14} allowDecimal={false} />
      <Press leftSection={<Split size={16} />} disabled={busy || Number(days) < 1 || Number(days) > 14 || steps.length > 9} onClick={() => void act(async () => {
        setDraft([...steps, ...await deadlinesApi.plan(board, item.id, Number(days), lang as Locale)]);
        setNotice(t('review_the_dates_and_save_the_plan_to_add_steps_to_your_calendar'));
      })}>{t('ask_the_agent')}</Press>
    </div>
    <form className={css.form} onSubmit={save}>
      <fieldset><legend>{t('steps')}</legend>
        {!steps.length && <p role="status">{t('no_steps_yet')}</p>}
        <ol className={css.steps}>{steps.map((step, index) => <li key={step.id}>
          <div className={css.stepTop}>
            <Checkbox checked={step.done} label={t('mark_step') + (index + 1)} classNames={{ label: 'sr-only' }} onChange={event => changeStep(step.id, { done: event.currentTarget.checked })} />
            <TextInput label={t('step') + (index + 1)} value={step.title} onChange={event => changeStep(step.id, { title: event.currentTarget.value })} maxLength={140} required />
            <Press aria-label={t('remove_step') + (index + 1)} onClick={() => setDraft(steps.filter(row => row.id !== step.id))}><Trash2 size={16} /></Press>
          </div>
          <TextInput type="date" label={t('plan_for')} value={step.plannedAt} onChange={event => changeStep(step.id, { plannedAt: event.currentTarget.value })} required />
        </li>)}</ol>
      </fieldset>
      {steps.some(step => step.plannedAt > item.dueAt) && <Feedback text={t('some_steps_are_scheduled_after_the_due_date')} />}
      <div className={css.actions}>
        <Press leftSection={<Plus size={16} />} disabled={steps.length >= 12 || busy} onClick={() => setDraft([...steps, { id: temporaryStepId(), title: '', plannedAt: item.dueAt, done: false }])}>{t('add_step')}</Press>
        <Press type="submit" disabled={busy || !draft}>{t('save_plan')}</Press>
      </div>
    </form>
    <Feedback text={error} error /><Feedback text={notice} />
    {!item.practiceId && <Press className={css.complete} leftSection={<Check size={18} />} disabled={busy} onClick={() => void act(async () => {
      await deadlinesApi.progress(board, item.id, { done: !done });
      if (!done && !draft) {
        onSubmitted();
      } else {
        setNotice(done ? t('task_reopened') : t('task_marked_as_submitted'));
        onChange();
      }
    })}>{done ? t('reopen_task') : t('mark_as_submitted')}</Press>}
  </section>;
}

export function DetailContent({ item, board, admin, onChange, onNotice, practices, children }: {
  item: DeadlineItem; board: string; admin: boolean; onChange: () => void; onNotice: (notice: 'saved' | 'deleted' | 'submitted') => void; practices: Practice[]; children?: React.ReactNode;
}) {
  const { t, lang } = useLocale();
  const [editing, setEditing] = useState(false);
  const [confirm, setConfirm] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const content = deadlineText(item, lang);
  async function remove() {
    setBusy(true); setError('');
    try { await deadlinesApi.remove(board, item.id); onNotice('deleted'); }
    catch (reason) { setError(errorText(reason, t)); }
    finally { setBusy(false); }
  }
  return <div className={css.detail}>
    <h3>{content.title}</h3>
    <p>{content.description}</p>
    <dl aria-live="polite"><div><dt>{t('due_date')}</dt><dd><time dateTime={item.dueAt}>{formatDate(item.dueAt, lang)}</time></dd></div>
      <div><dt>{t('created')}</dt><dd><time dateTime={item.createdAt}>{formatDate(item.createdAt, lang)}</time></dd></div></dl>
    {item.assessment && <section className={css.section} aria-labelledby="assessment-heading">
      <h3 id="assessment-heading">{t('zaglotus_s_assessment')}</h3>
      <TreatNutrition assessment={item.assessment} />
      <p className={css.assessmentNote}>{t('the_agent_estimates_effort_and_complexity_easy_tasks_are_richer_in_carbs_while_hard_tasks_are_richer_in_protein')}</p>
    </section>}
    {admin && <div className={css.actions}>
      <Press leftSection={<Pencil size={16} />} onClick={() => setEditing(value => !value)}>{t('edit_2')}</Press>
      <Press leftSection={<Trash2 size={16} />} onClick={() => setConfirm(true)}>{t('delete')}</Press>
    </div>}
    {editing && <DeadlineForm board={board} practices={practices} item={item} onSaved={() => { setEditing(false); onNotice('saved'); }} />}
    {children}
    <StepEditor board={board} item={item} onChange={onChange} onSubmitted={() => onNotice('submitted')} />
    <Modal opened={confirm} onClose={() => setConfirm(false)} title={t('delete_deadline')} closeButtonProps={{ 'aria-label': t('close') }}>
      <p>{t('the_deadline_and_its_personal_plans_will_be_removed_for_all_members')}</p>
      <Feedback text={error} error />
      <div className={css.actions}><Press onClick={() => setConfirm(false)}>{t('cancel')}</Press>
        <Press onClick={() => void remove()} disabled={busy}>{t('delete_deadline_2')}</Press></div>
    </Modal>
  </div>;
}

export function DeadlineDrawer({ opened, onClose, creating, children }: {
  opened: boolean; onClose: () => void; creating: boolean; children: React.ReactNode;
}) {
  const { t } = useLocale();
  return <Drawer opened={opened} onClose={onClose} position="right" size="var(--drawer-width)"
    title={<h2 className={css.drawerTitle}>{creating ? t('new_deadline') : t('task_details_2')}</h2>}
    closeButtonProps={{ 'aria-label': t('close_details') }}>
    {children}
  </Drawer>;
}
