import path from 'path';
import { describe, expect, it } from 'vitest';
import { isLocalBackend, playgroundKey, playgroundKeyFile } from './playgroundKey';

const ROOT = '/repo';
const files = (content: Record<string, string>) => (file: string) => {
  if (!(file in content)) throw new Error('ENOENT');
  return content[file];
};

describe('playgroundKey', () => {
  it('uses AGENT_PLAYGROUND_KEY without reading any file, even for another machine', () => {
    const read = () => { throw new Error('must not read'); };
    expect(playgroundKey({ AGENT_PLAYGROUND_KEY: 'var-key' }, ROOT, read)).toBe('var-key');
    expect(playgroundKey({ AGENT_PLAYGROUND_KEY: 'var-key', BACKEND_URL: 'https://api.example.com' }, ROOT, read)).toBe('var-key');
  });

  it('reads the key the local backend generated, trimmed', () => {
    const read = files({ '/repo/backend/data/playground.key': 'generated-key\n' });
    expect(playgroundKey({}, ROOT, read)).toBe('generated-key');
    expect(playgroundKey({ BACKEND_URL: 'http://127.0.0.1:8080' }, ROOT, read)).toBe('generated-key');
  });

  it('never sends the local key to another machine', () => {
    const read = files({ '/repo/backend/data/playground.key': 'generated-key' });
    expect(playgroundKey({ BACKEND_URL: 'http://192.168.0.10:8080' }, ROOT, read)).toBeNull();
    expect(playgroundKey({ BACKEND_URL: 'https://agent.example.com' }, ROOT, read)).toBeNull();
  });

  it('has no key while the backend has not written one', () => {
    expect(playgroundKey({}, ROOT, files({}))).toBeNull();
    expect(playgroundKey({}, ROOT, files({ '/repo/backend/data/playground.key': '  \n' }))).toBeNull();
  });

  it('follows AGENT_DATA_DIR and AGENT_PLAYGROUND_KEY_FILE, relative to backend/', () => {
    expect(playgroundKeyFile({}, ROOT)).toBe(path.resolve('/repo/backend/data/playground.key'));
    expect(playgroundKeyFile({ AGENT_DATA_DIR: '../data' }, ROOT)).toBe(path.resolve('/repo/data/playground.key'));
    expect(playgroundKeyFile({ AGENT_PLAYGROUND_KEY_FILE: '/keys/pg.key' }, ROOT)).toBe(path.resolve('/keys/pg.key'));
  });
});

describe('isLocalBackend', () => {
  it('accepts only addresses of this machine', () => {
    expect(isLocalBackend('http://localhost:8080')).toBe(true);
    expect(isLocalBackend('http://[::1]:8080')).toBe(true);
    expect(isLocalBackend('http://backend:8080')).toBe(false);
    expect(isLocalBackend('not a url')).toBe(false);
  });
});
