import { Skeleton } from '@mantine/core';
import { CircleAlert, Inbox, RotateCw } from 'lucide-react';
import type { ReactNode } from 'react';
import { errorText, useLocale } from '../locale';
import { Press } from './Press';
import styles from './ui.module.css';

export function ListState({ loading, error, retry, empty, children }: {
  loading: boolean; error?: unknown; retry: () => void; empty?: boolean; children: ReactNode;
}) {
  const { t } = useLocale();
  if (loading) return <div className={styles.state} aria-busy="true" aria-label={t('loading')}>
    <Skeleton height="var(--skeleton-height)" radius="var(--round-card)" />
    <Skeleton height="var(--skeleton-height)" radius="var(--round-card)" />
  </div>;
  if (error) return <div className={styles.message} role="alert">
    <CircleAlert /><p>{errorText(error, t)}</p>
    <Press leftSection={<RotateCw size={16} />} onClick={retry}>{t('retry')}</Press>
  </div>;
  if (empty) return <div className={styles.message} role="status"><Inbox /><p>{t('nothing_found')}</p></div>;
  return <>{children}</>;
}
