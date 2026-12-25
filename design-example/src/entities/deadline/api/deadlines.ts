import type { DeadlineItem, DeadlinePage, Draft, Lane, Locale, QueueView, StepDraft } from '../../model';
import { request } from '../../../shared/api/client';

export const deadlinesApi = {
  list: (board: string, params: URLSearchParams, signal: AbortSignal) => request<DeadlinePage>(`/boards/${board}/deadlines?${params}`, 'GET', undefined, signal),
  detail: (board: string, id: string, signal: AbortSignal) => request<DeadlineItem>(`/boards/${board}/deadlines/${id}`, 'GET', undefined, signal),
  save: (board: string, draft: Draft, id?: string) => request<DeadlineItem>(`/boards/${board}/deadlines${id ? '/' + id : ''}`, id ? 'PATCH' : 'POST', draft),
  remove: (board: string, id: string) => request<{ ok: boolean }>(`/boards/${board}/deadlines/${id}`, 'DELETE'),
  progress: (board: string, id: string, input: { done?: boolean; lane?: Lane; steps?: StepDraft[] }) => request<DeadlineItem>(`/boards/${board}/deadlines/${id}/progress`, 'PUT', input),
  plan: (board: string, id: string, days: number, lang: Locale) => request<StepDraft[]>(`/boards/${board}/deadlines/${id}/plan`, 'POST', { days, lang }),
};

export const queueApi = {
  read: (board: string, id: string, signal: AbortSignal) =>
    request<QueueView>(`/boards/${board}/deadlines/${id}/queue`, 'GET', undefined, signal),
  change: (board: string, id: string, action: 'join' | 'leave' | 'serve', entryId?: string) =>
    request<QueueView>(`/boards/${board}/deadlines/${id}/queue`, 'POST', { action, entryId }),
};
