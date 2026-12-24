import type { BoardWithRole, Invitation, Members, PlannerData, Workspace } from '../../model';
import { request } from '../../../shared/api/client';

export const boardsApi = {
  list: (signal: AbortSignal) => request<Workspace>('/boards', 'GET', undefined, signal),
  create: (name: string, groupCode?: string) => request<BoardWithRole>('/boards', 'POST', { name, groupCode }),
  planner: (board: string, signal: AbortSignal) => request<PlannerData>(`/boards/${board}/planner`, 'GET', undefined, signal),
  members: (board: string, signal: AbortSignal) => request<Members>(`/boards/${board}/members`, 'GET', undefined, signal),
  invite: (board: string, email: string) => request<Invitation>(`/boards/${board}/invitations`, 'POST', { email }),
  accept: (id: string) => request<BoardWithRole>(`/invitations/${id}/accept`, 'POST', {}),
};
