import { ArrowUpRight, CircleCheck } from 'lucide-react';
import { Link } from 'react-router-dom';
import { deadlineText, kindLabel, TreatNutrition, treatName } from '../../../entities/deadline';
import type { DeadlineItem } from '../../../entities/model';
import { formatDate, useLocale } from '../../../shared/locale';
import { deadlineDragType, petDeadlineDragType } from '../model/deadlineDrag';
import css from './board.module.css';

export function DeadlineCard({ item, to, compact = false, dragMode }: { item: DeadlineItem; to: string; compact?: boolean; dragMode?: 'feed' | 'kanban' }) {
  const { t, lang } = useLocale();
  const content = deadlineText(item, lang);
  const closed = Boolean(item.progress?.closedAt);
  const done = item.steps.filter(step => step.done).length;
  const food = treatName(item.assessment?.treat, t);
  return <li className={css.task} draggable={dragMode ? true : undefined}
    onDragStart={dragMode ? event => {
      if (dragMode === 'kanban') event.dataTransfer.setData(deadlineDragType, item.id);
      if (!item.practiceId && !closed) event.dataTransfer.setData(petDeadlineDragType, item.id);
      event.dataTransfer.effectAllowed = 'move';
    } : undefined}>
    <Link className={compact ? css.taskLink + ' ' + css.compact : css.taskLink} to={to} draggable={false}>
      <span className={css.treatTile} data-treat={item.assessment?.treat}>
        <img draggable={false} src={item.foodUrl || '/food.webp'} alt={food} title={food} />
      </span>
      <div className={css.taskName}>
        <strong>{content.title}</strong>
        {!compact && <small>{kindLabel(item.kind, t)}{item.steps.length > 0 && ' · ' + done + '/' + item.steps.length}</small>}
      </div>
      {item.assessment && <div className={css.taskFacts}><TreatNutrition assessment={item.assessment} difficultyOnly={compact} /></div>}
      <time className={css.due} dateTime={item.dueAt}>{formatDate(item.dueAt, lang)}</time>
      {!compact && (closed ? <CircleCheck className={css.closed} size={19} aria-label={t('submitted')} /> : <ArrowUpRight size={19} aria-hidden="true" />)}
    </Link>
  </li>;
}
