import { useEffect, useRef } from 'react';

/** Calls `load` now, every `ms` while the tab is visible, when it becomes visible again and when `key` changes. */
export function useVisiblePolling(load: () => void, ms: number, key: unknown) {
  const latest = useRef(load);
  latest.current = load;
  useEffect(() => {
    const tick = () => {
      if (document.visibilityState === 'visible') latest.current();
    };
    tick();
    const timer = setInterval(tick, ms);
    document.addEventListener('visibilitychange', tick);
    return () => {
      clearInterval(timer);
      document.removeEventListener('visibilitychange', tick);
    };
  }, [ms, key]);
}
