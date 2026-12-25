import type { DeadlineItem, Kind } from '../../model';
import type { useLocale } from '../../../shared/locale';

export function kindLabel(kind: Kind, t: ReturnType<typeof useLocale>['t']) {
  return { code: t('development'), study: t('study'), design: t('design') }[kind];
}

export function deadlineText(item: DeadlineItem, lang: string) {
  return lang === 'en' && item.translation ? item.translation : item;
}
