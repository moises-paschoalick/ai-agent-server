export interface StopAnswer {
  /** POST /threads/{id}/stop. */
  stop: () => Promise<{ stopped: boolean }>;
  /** Whether the answer has arrived, whole or not. */
  ended: () => boolean;
  /** Gives up waiting for the answer. */
  abort: () => void;
  sleep?: (ms: number) => Promise<void>;
}

const RETRY_MS = 500;
const TRIES = 120;

/**
 * Stops an answer still being given: the server then ends it, with the text written so far. Right after sending
 * there may be nothing to stop yet (the files are being read), so it asks again until there is. When the server
 * cannot be asked, or there is never anything to stop, the request is dropped.
 */
export async function stopAnswer({ stop, ended, abort, sleep = (ms) => new Promise((done) => setTimeout(done, ms)) }: StopAnswer): Promise<void> {
  for (let i = 0; i < TRIES && !ended(); i++) {
    try {
      if ((await stop()).stopped) return;
    } catch {
      break;
    }
    await sleep(RETRY_MS);
  }
  if (!ended()) abort();
}
