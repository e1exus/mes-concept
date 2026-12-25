import { useCallback, useState } from 'react';
import { ListOrdered, UserCheck, UserPlus } from 'lucide-react';
import { errorText, formatDate, useLocale } from '../../../shared/locale';
import { Feedback, ListState, Press } from '../../../shared/ui';
import { queueApi } from '../../../entities/deadline';
import css from '../../../shared/ui/form.module.css';
import type { QueueView } from '../../../entities/model';

export function SubmissionQueue({ view, loading, error: loadError, retry, board, deadline, userId, admin, submitted, onChange }: {
  view?: QueueView; loading: boolean; error?: unknown; retry: () => void;
  board: string; deadline: string; userId?: string; admin: boolean; submitted: boolean; onChange: () => void;
}) {
  const { t, lang } = useLocale();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const act = useCallback(async (action: 'join' | 'leave' | 'serve', entryId?: string) => {
    setBusy(true); setError(''); setNotice('');
    try {
      await queueApi.change(board, deadline, action, entryId);
      setNotice({
        join: t('you_joined_the_queue'),
        leave: t('you_left_the_queue'),
        serve: t('submission_accepted'),
      }[action]);
      onChange();
    } catch (reason) { setError(errorText(reason, t)); retry(); }
    finally { setBusy(false); }
  }, [board, deadline, onChange, retry, t]);
  const entries = view?.entries || [];
  const waiting = entries.filter(row => !row.servedAt);
  const mine = entries.find(row => row.userId === userId);
  const practice = view?.practice;
  return <section className={css.section} aria-labelledby="queue-heading">
    <h3 id="queue-heading" className={css.inline}><ListOrdered size={19} />{t('submission_queue')}</h3>
    {practice && <p>
      {lang === 'en' ? practice.titleEn || practice.title : practice.title} · <time dateTime={practice.date}>{formatDate(practice.date, lang)}</time> · <time dateTime={practice.startsAt}>{practice.startsAt}</time> · {t('room')} {practice.room}
    </p>}
    <ListState loading={loading && !view} error={loadError} retry={retry} empty={!entries.length}>
      <ol className={css.queue} aria-live="polite">
        {waiting.map((row, i) => <li key={row.id}><strong>{row.name}</strong>{i === 0 && <span>{t('up_next')}</span>}</li>)}
      </ol>
      {waiting.length === 0 && <p role="status">{t('nobody_is_waiting')}</p>}
      {entries.some(row => row.servedAt) && <ul className={css.queue}>{entries.filter(row => row.servedAt).map(row => <li key={row.id}>
        <strong>{row.name}</strong><span>{t('submitted')}</span>
      </li>)}</ul>}
    </ListState>
    <div className={css.actions}>
      {practice && !submitted && !mine && <Press leftSection={<UserPlus size={16} />} disabled={busy} onClick={() => void act('join')}>{t('join_queue')}</Press>}
      {mine && !mine.servedAt && <Press disabled={busy} onClick={() => void act('leave')}>{t('leave_queue')}</Press>}
      {admin && waiting[0] && <Press leftSection={<UserCheck size={16} />} disabled={busy} onClick={() => void act('serve', waiting[0].id)}>{t('accept_first')}</Press>}
    </div>
    <Feedback text={error} error /><Feedback text={notice} />
  </section>;
}
