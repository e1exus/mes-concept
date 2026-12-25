import { useEffect, useRef, useState } from 'react';
import { NativeSelect } from '@mantine/core';
import { Leaf } from 'lucide-react';
import { deadlineText } from '../../../entities/deadline';
import type { BoardSummary, DeadlineItem } from '../../../entities/model';
import { dateKey, errorText, taskCount, useLocale } from '../../../shared/locale';
import { Feedback, Press } from '../../../shared/ui';
import { petDeadlineDragType } from '../model/deadlineDrag';
import css from './board.module.css';

export function PetPanel({ summary, items, onFeed, busy }: {
  summary?: BoardSummary;
  items: DeadlineItem[];
  onFeed: (id: string) => Promise<void>;
  busy: boolean;
}) {
  const { lang, t } = useLocale();
  const [today, setToday] = useState(() => dateKey(new Date()));
  useEffect(() => {
    const interval = window.setInterval(() => setToday(dateKey(new Date())), 30_000);
    return () => clearInterval(interval);
  }, []);
  const fed = summary?.feedings ?? 0;
  const last = summary?.recent.at(-1);
  const hasSummary = Boolean(summary);
  const previousFeedingCount = useRef<number | undefined>(undefined);
  const [feeding, setFeeding] = useState<{ id: string; foodUrl?: string }>();
  const [selection, setSelection] = useState('');
  const [dropOver, setDropOver] = useState(false);
  const [error, setError] = useState('');
  const activeFeed = useRef(false);
  const available = items.filter(item => !item.progress?.closedAt && !item.practiceId);
  const selected = available.some(item => item.id === selection) ? selection : '';
  async function feed(id: string) {
    const item = available.find(candidate => candidate.id === id);
    if (!item || busy || activeFeed.current) return;
    activeFeed.current = true;
    setError('');
    try {
      await onFeed(id);
      setFeeding({ id: item.id, foodUrl: item.foodUrl });
      setSelection('');
    } catch (reason) {
      setError(errorText(reason, t));
    } finally {
      activeFeed.current = false;
    }
  }
  useEffect(() => {
    if (!hasSummary) return;
    if (!activeFeed.current && previousFeedingCount.current !== undefined && fed > previousFeedingCount.current && last) setFeeding(last);
    previousFeedingCount.current = fed;
  }, [fed, hasSummary, last]);
  const fedToday = last && (last.createdAt.length === 10 ? last.createdAt : dateKey(new Date(last.createdAt))) === today;
  const total = summary?.total ?? 0;
  const done = summary?.done ?? 0;
  const percent = total ? Math.round(done / total * 100) : 0;
  const eating = Boolean(feeding);
  return <aside className={css.petColumn} aria-label={t('pet_and_progress')}>
    <section className={css.petPanel}>
      <div className={css.petHead}>
        <div><p>{t('my_pet')}</p><h2>{lang === 'ru' && summary?.pet.name ? summary.pet.name : t('zaglotus')}</h2></div>
        <span className={css.petState}><span />{fedToday ? t('fed_today') : t('hungry')}</span>
      </div>
      <div className={css.terrarium} data-eating={eating} data-over={dropOver}
        onDragOver={event => {
          if (busy || !available.length || !event.dataTransfer.types.includes(petDeadlineDragType)) return;
          event.preventDefault();
          event.dataTransfer.dropEffect = 'move';
          setDropOver(true);
        }}
        onDragLeave={event => {
          if (!event.currentTarget.contains(event.relatedTarget as Node | null)) setDropOver(false);
        }}
        onDrop={event => {
          event.preventDefault();
          setDropOver(false);
          void feed(event.dataTransfer.getData(petDeadlineDragType));
        }}>
        <div className={css.orbitOuter} /><div className={css.orbitInner} />
        <img className={css.pet} src={fedToday && !eating ? '/zaglotus.webp' : '/zaglotus-hungry.webp'}
          alt={fedToday ? t('fed_zaglotus') : t('hungry_zaglotus')} />
        {eating && <img key={feeding?.id} className={css.treat} src={feeding?.foodUrl || '/food.webp'}
          alt="" onAnimationEnd={() => setFeeding(undefined)} />}
      </div>
      <form className={css.feedForm} onSubmit={event => { event.preventDefault(); void feed(selected); }}>
        <NativeSelect label={t('task_to_feed')}
          value={selected} disabled={busy || !available.length}
          onChange={event => setSelection(event.currentTarget.value)}
          data={[
            { value: '', label: t('choose_a_task') },
            ...available.map(item => ({ value: item.id, label: deadlineText(item, lang).title })),
          ]} />
        <Press type="submit" disabled={busy || !selected}>{t('feed')}</Press>
      </form>
      {error && <Feedback text={error} error />}
      <div className={css.petFoot} role="status">
        <span className={css.foodIcon}><Leaf size={18} /></span>
        <div><strong>{t('deadlines_eaten')}</strong><small>{t('drop_a_task_here')}</small></div>
        <span key={fed} className={css.feedNumber}>{fed}</span>
      </div>
    </section>
    <section className={css.progressPanel}>
      <div className={css.dial} style={{ '--dial-turn': percent + '%' } as React.CSSProperties}><span>{percent}%</span></div>
      <div><h2>{t('my_progress')}</h2><p>{t('submitted')} {done} / {taskCount(total, lang)}</p></div>
    </section>
  </aside>;
}
