import { ws } from 'msw';
import { setupWorker } from 'msw/browser';
import { socketUrl } from '../../shared/api/client';
import type { BoardEvent } from '../../entities/model';
import { authorizeSubscription, createHttpHandlers } from './http';
import { read, write } from './store';

const updates = ws.link(socketUrl);
const bus = new BroadcastChannel('zaglotus-board-events');
const subscriptions = new Map<string, { boardId: string; userId: string; send: (data: string) => void }>();
function dispatch(event: BoardEvent) {
  for (const sub of subscriptions.values()) {
    if (sub.boardId === event.boardId && (!event.userId || event.userId === sub.userId)) sub.send(JSON.stringify(event));
  }
}
bus.onmessage = ({ data }: MessageEvent<BoardEvent>) => dispatch(data);
function broadcast(boardId: string, userId?: string) {
  const event: BoardEvent = { type: 'board.changed', boardId, userId };
  dispatch(event);
  bus.postMessage(event);
}
const socketHandler = updates.addEventListener('connection', ({ client }) => {
  const boardId = client.url.searchParams.get('board') || '';
  client.addEventListener('message', ({ data }) => {
    try {
      const userId = authorizeSubscription(read(), boardId, String(data));
      subscriptions.set(client.id, { boardId, userId, send: data => client.send(data) });
      client.send(JSON.stringify({ type: 'ready' }));
    } catch { client.close(1008, 'Subscription denied'); }
  });
  client.addEventListener('close', () => subscriptions.delete(client.id));
});

export const worker = setupWorker(socketHandler, ...createHttpHandlers({
  read, write, broadcast,
  transact: navigator.locks ? run => navigator.locks.request('zaglotus-mock-write', run) : undefined,
}));
