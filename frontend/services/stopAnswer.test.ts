import { describe, expect, it, vi } from 'vitest';
import { stopAnswer } from './stopAnswer';

const sleep = async () => {};

describe('stopping an answer', () => {
  it('asks once and leaves the server to end the answer', async () => {
    const stop = vi.fn().mockResolvedValue({ stopped: true });
    const abort = vi.fn();
    await stopAnswer({ stop, abort, ended: () => false, sleep });
    expect(stop).toHaveBeenCalledTimes(1);
    expect(abort).not.toHaveBeenCalled();
  });

  it('asks again while the run does not exist yet', async () => {
    const stop = vi.fn().mockResolvedValueOnce({ stopped: false }).mockResolvedValueOnce({ stopped: false }).mockResolvedValue({ stopped: true });
    const abort = vi.fn();
    await stopAnswer({ stop, abort, ended: () => false, sleep });
    expect(stop).toHaveBeenCalledTimes(3);
    expect(abort).not.toHaveBeenCalled();
  });

  it('does nothing more when the answer ends meanwhile', async () => {
    let over = false;
    const stop = vi.fn().mockImplementation(async () => { over = true; return { stopped: false }; });
    const abort = vi.fn();
    await stopAnswer({ stop, abort, ended: () => over, sleep });
    expect(stop).toHaveBeenCalledTimes(1);
    expect(abort).not.toHaveBeenCalled();
  });

  it('drops the request when the server cannot be asked or never has anything to stop', async () => {
    const abort = vi.fn();
    await stopAnswer({ stop: vi.fn().mockRejectedValue(new Error('down')), abort, ended: () => false, sleep });
    expect(abort).toHaveBeenCalledTimes(1);
    await stopAnswer({ stop: vi.fn().mockResolvedValue({ stopped: false }), abort, ended: () => false, sleep });
    expect(abort).toHaveBeenCalledTimes(2);
  });
});
