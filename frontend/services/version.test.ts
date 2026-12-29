import { readFileSync } from 'fs';
import path from 'path';
import { describe, expect, it } from 'vitest';
import pkg from '../package.json';
import { builtAtLabel, frontendVersion, versionNotice } from './version';

describe('versionNotice', () => {
  const front = { version: '0.1.0', builtAt: '2026-12-22T18:40:00.000Z' };

  it('says nothing when both are on the same version, whatever their build times', () => {
    expect(versionNotice(front, { version: '0.1.0', builtAt: '2026-12-22T18:40:07.000Z' })).toBeNull();
  });

  it('shows the backend when its version differs', () => {
    const back = { version: '0.0.1-SNAPSHOT', builtAt: '2026-12-01T10:00:00Z' };
    expect(versionNotice(front, back)).toEqual(back);
  });

  it('says nothing when the backend did not answer', () => {
    expect(versionNotice(front, null)).toBeNull();
  });
});

describe('builtAtLabel', () => {
  it('shows the build time in the reader\'s time zone, in the same format for every language', () => {
    expect(builtAtLabel('2026-12-22T18:40:00Z', 'America/Sao_Paulo')).toBe('2026-12-22 15:40');
    expect(builtAtLabel('2026-12-22T23:05:00Z', 'America/Sao_Paulo')).toBe('2026-12-22 20:05');
    expect(builtAtLabel('2026-12-22T23:05:00Z', 'UTC')).toBe('2026-12-22 23:05');
  });

  it('is null without a build time or with an unreadable one', () => {
    expect(builtAtLabel(null)).toBeNull();
    expect(builtAtLabel('not a date')).toBeNull();
  });
});

describe('the frontend version', () => {
  it('comes from package.json, with the build time', () => {
    expect(frontendVersion.version).toBe(pkg.version);
    expect(Number.isNaN(new Date(frontendVersion.builtAt!).getTime())).toBe(false);
  });

  it('is the same as the backend version in build.gradle', () => {
    const gradle = readFileSync(path.resolve(__dirname, '../../backend/build.gradle'), 'utf8');
    const backend = gradle.match(/^version\s*=\s*'([^']+)'/m)?.[1];
    expect(backend, 'backend/build.gradle has no version').toBeDefined();
    expect(`frontend ${pkg.version}, backend ${backend}`).toBe(`frontend ${backend}, backend ${backend}`);
  });
});
