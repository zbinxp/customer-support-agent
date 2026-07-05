import { useEffect, useMemo, useState } from 'react';
import type { RunEvent } from './types';

const eventTypes = [
  'RUN_STARTED',
  'WORKFLOW_NODE_STARTED',
  'WORKFLOW_NODE_COMPLETED',
  'WORKFLOW_NODE_FAILED',
  'MODEL_CALL_STARTED',
  'MODEL_CALL_COMPLETED',
  'TOOL_CALL_STARTED',
  'TOOL_CALL_COMPLETED',
  'TOOL_CALL_FAILED',
  'APPROVAL_REQUIRED',
  'APPROVAL_GRANTED',
  'RUN_COMPLETED',
  'RUN_FAILED',
  'RUN_CANCELED'
];

export function useRunEvents(runId?: string) {
  const [events, setEvents] = useState<RunEvent[]>([]);
  const [connectionState, setConnectionState] = useState<'idle' | 'connecting' | 'open' | 'closed' | 'error'>('idle');

  useEffect(() => {
    if (!runId) {
      setEvents([]);
      setConnectionState('idle');
      return;
    }

    setEvents([]);
    setConnectionState('connecting');
    const source = new EventSource(`/api/agent-runs/${runId}/events`);
    const seen = new Set<string>();

    const pushEvent = (message: MessageEvent<string>) => {
      try {
        const event = JSON.parse(message.data) as RunEvent;
        if (!seen.has(event.id)) {
          seen.add(event.id);
          setEvents((current) => [...current, event]);
        }
      } catch {
        setConnectionState('error');
      }
    };

    source.onopen = () => setConnectionState('open');
    source.onerror = () => {
      setConnectionState((current) => (current === 'open' ? 'closed' : 'error'));
      source.close();
    };
    eventTypes.forEach((type) => source.addEventListener(type, pushEvent as EventListener));
    source.onmessage = pushEvent;

    return () => {
      eventTypes.forEach((type) => source.removeEventListener(type, pushEvent as EventListener));
      source.close();
      setConnectionState('closed');
    };
  }, [runId]);

  return useMemo(() => ({ events, connectionState }), [events, connectionState]);
}
