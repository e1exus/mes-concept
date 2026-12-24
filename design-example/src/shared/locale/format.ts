import { ApiError } from '../api/client';
import type { useLocale } from './LocaleProvider';
import { i18n } from './i18n';

type Translate = ReturnType<typeof useLocale>['t'];

export function formatDate(date: string, lang: string, options: Intl.DateTimeFormatOptions = { day: 'numeric', month: 'short' }) {
  return new Intl.DateTimeFormat(lang, options).format(new Date(date.length === 10 ? date + 'T12:00:00' : date));
}
export function taskCount(count: number, lang: string) {
  return i18n.getFixedT(lang)('taskCount', { count });
}

export function errorText(error: unknown, t: Translate) {
  const code = error instanceof ApiError ? error.code : 'network';
  const labels: Record<string, string> = {
    invalid: t('errors.invalid'),
    duplicate: t('errors.duplicate'),
    credentials: t('errors.credentials'),
    unauthorized: t('errors.unauthorized'),
    forbidden: t('errors.forbidden'),
    missing: t('errors.missing'),
    expired: t('errors.expired'),
    queueRequired: t('errors.queueRequired'),
    queueExists: t('errors.queueExists'),
    queueChanged: t('errors.queueChanged'),
    network: t('errors.network'),
  };
  return labels[code] || labels.network;
}

export function dateKey(date: Date) {
  return [date.getFullYear(), String(date.getMonth() + 1).padStart(2, '0'), String(date.getDate()).padStart(2, '0')].join('-');
}
