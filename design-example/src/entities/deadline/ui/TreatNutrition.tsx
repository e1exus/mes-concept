import type { TreatAssessment } from '../../model';
import { useLocale } from '../../../shared/locale';
import css from './treat-nutrition.module.css';

export function treatName(treat: TreatAssessment['treat'] | undefined, t: ReturnType<typeof useLocale>['t']) {
  switch (treat) {
    case 'jam-cookie': return t('jam_cookie');
    case 'macaron': return t('matcha_macaron');
    case 'brownie': return t('chocolate_brownie');
    default: return t('treat');
  }
}

function Difficulty({ level }: { level: TreatAssessment['difficulty'] }) {
  const { t } = useLocale();
  const difficulty = { easy: t('easy'), medium: t('medium'), hard: t('hard') }[level];
  return <span className={css.difficulty} data-level={level} title={t('difficulty_estimated_by_the_agent')}>{difficulty}</span>;
}

export function TreatNutrition({ assessment, difficultyOnly = false }: { assessment: TreatAssessment; difficultyOnly?: boolean }) {
  const { t } = useLocale();
  const difficulty = <Difficulty level={assessment.difficulty} />;
  if (difficultyOnly) return <div className={css.row}>{difficulty}</div>;
  const metrics = [
    { id: 'calories', value: assessment.calories, full: t('calories'), unit: t('kcal') },
    { id: 'protein', value: assessment.protein, full: t('protein'), unit: t('p') },
    { id: 'fat', value: assessment.fat, full: t('fat'), unit: t('f') },
    { id: 'carbs', value: assessment.carbs, full: t('carbs'), unit: t('c') },
  ];
  return <div className={css.row}>
    {difficulty}
    <dl className={css.metrics} aria-label={t('estimated_nutrition')}>
      {metrics.map((metric, index) => <div key={metric.id}>
        <dt className="sr-only">{metric.full}</dt>
        <dd title={metric.full}>{index === 0 ? metric.value + ' ' + metric.unit : metric.unit + ' ' + metric.value}</dd>
      </div>)}
    </dl>
  </div>;
}
