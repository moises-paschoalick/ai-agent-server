import type { BackendVersion } from './api';

export interface BuildVersion {
  version: string;
  builtAt: string | null;
}

/** The frontend's own version and build time, embedded by Vite. */
export const frontendVersion: BuildVersion = { version: __APP_VERSION__, builtAt: __APP_BUILT_AT__ };

export function fromBackend(answer: BackendVersion): BuildVersion {
  return { version: answer.version, builtAt: answer.built_at };
}

/**
 * The build time in the reader's time zone, as `2026-12-22 15:40` whatever the browser's language (12/22 or 22/12
 * would depend on it), or null when unknown or unreadable. The time zone is a parameter only for the tests.
 */
export function builtAtLabel(builtAt: string | null, timeZone?: string): string | null {
  if (!builtAt) return null;
  const date = new Date(builtAt);
  if (Number.isNaN(date.getTime())) return null;
  const parts = Object.fromEntries(
    new Intl.DateTimeFormat('en-US', {
      year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hourCycle: 'h23', timeZone,
    }).formatToParts(date).map((p) => [p.type, p.value]),
  );
  return `${parts.year}-${parts.month}-${parts.day} ${parts.hour}:${parts.minute}`;
}

/**
 * The backend to show beside the frontend: only when its version differs. Frontend and backend are built apart, so
 * their build times never match and do not count; no answer from the backend shows nothing.
 */
export function versionNotice(front: BuildVersion, back: BuildVersion | null): BuildVersion | null {
  if (!back || back.version === front.version) return null;
  return back;
}
