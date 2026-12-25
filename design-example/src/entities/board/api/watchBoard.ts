import type { BoardEvent } from '../../model';
import { getToken, socketUrl } from '../../../shared/api/client';

export function watchBoard(boardId: string, onChange: (changed: boolean) => void, onState: (online: boolean) => void) {
  let socket: WebSocket;
  let retry: number;
  let stopped = false;
  function connect() {
    const url = new URL(socketUrl);
    url.searchParams.set('board', boardId);
    socket = new WebSocket(url);
    socket.onopen = () => socket.send(JSON.stringify({ type: 'subscribe', token: getToken() }));
    socket.onmessage = ({ data }) => {
      try {
        const event: BoardEvent | { type: 'ready' } = JSON.parse(data);
        if (event.type === 'ready') {
          onState(true);
          onChange(false);
        } else if (event.type === 'board.changed' && event.boardId === boardId) {
          onChange(true);
        }
      } catch {
        // Ignore malformed messages.
      }
    };
    socket.onclose = ({ code }) => {
      if (stopped) return;
      onState(false);
      if (code !== 1008) retry = window.setTimeout(connect, 2000);
    };
  }
  connect();
  return () => {
    stopped = true;
    clearTimeout(retry);
    socket.close();
  };
}
