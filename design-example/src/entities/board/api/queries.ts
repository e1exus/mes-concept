import { queryOptions } from '@tanstack/react-query';
import { boardsApi } from './boards';

export const boardKeys = {
  workspace: ['workspace'] as const,
  board: (id: string) => ['board', id] as const,
};

export const workspaceQuery = queryOptions({
  queryKey: boardKeys.workspace,
  queryFn: ({ signal }) => boardsApi.list(signal),
});

export function membersQuery(id: string) {
  return queryOptions({
    queryKey: [...boardKeys.board(id), 'members'],
    queryFn: ({ signal }) => boardsApi.members(id, signal),
  });
}

export function plannerQuery(id: string) {
  return queryOptions({
    queryKey: [...boardKeys.board(id), 'planner'],
    queryFn: ({ signal }) => boardsApi.planner(id, signal),
  });
}
