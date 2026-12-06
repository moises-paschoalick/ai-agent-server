import { describe, expect, it } from 'vitest';
import { Message, MessageRole } from '../types';
import { Attachment, attachmentsBody, checkFile, formatDuration, formatSize, kindOf, sentFiles, storedMessage } from './files';

const MB = 1024 * 1024;
const file = (name: string, type: string, size = 1000) => ({ name, type, size });
const attached = (kind: Attachment['kind'], size = 1000): Attachment => ({ id: kind, kind, name: `a.${kind}`, size, data: `data:${kind}` });

describe('files of the chat', () => {
  it('recognizes files by type or name', () => {
    expect(kindOf(file('a.pdf', ''))).toBe('document');
    expect(kindOf(file('a.m4a', 'video/mp4'))).toBe('audio');
    expect(kindOf(file('a', 'audio/ogg'))).toBe('audio');
    expect(kindOf(file('a.xlsx', 'application/zip'))).toBeNull();
  });

  it('checks type, size and count before attaching', () => {
    expect(checkFile(file('a.pdf', 'application/pdf', 10 * MB), [])).toBeNull();
    expect(checkFile(file('a.xlsx', 'application/zip'), [])).toContain('only images, PDF and audio');
    expect(checkFile(file('a.pdf', 'application/pdf', 12 * MB), [])).toContain('10 MB');
    expect(checkFile(file('a.mp3', 'audio/mpeg', 21 * MB), [])).toContain('20 MB');
    expect(checkFile(file('a.mp3', 'audio/mpeg', 0), [])).toContain('empty');
    expect(checkFile(file('a.pdf', 'application/pdf'), Array(4).fill(attached('audio')))).toContain('At most 4');
    expect(checkFile(file('a.pdf', 'application/pdf'), Array(4).fill(attached('image')))).toBeNull();
    expect(checkFile(file('a.pdf', 'application/pdf', 9 * MB), [attached('audio', 12 * MB)])).toContain('20 MB in total');
    expect(checkFile(file('a.bmp', 'image/bmp'), [])).toContain('Only PNG');
    expect(checkFile(file('a.png', 'image/png', 5 * MB), Array(3).fill(attached('image', 5 * MB)))).toBeNull();
  });

  it('sends images as before and the models only with files', () => {
    const models = { transcription: ' openai:whisper-1 ', image: '' };
    expect(attachmentsBody([], models)).toEqual({});
    expect(attachmentsBody([attached('image')], models)).toEqual({ images: ['data:image'] });
    expect(attachmentsBody([attached('image'), attached('audio')], models)).toEqual({
      images: ['data:image'], files: [{ name: 'a.audio', data: 'data:audio' }], transcription_model: 'openai:whisper-1',
    });
  });

  it('tells a stored message from one the server refused', () => {
    const user = (content: string, files?: Message['files']): Message => ({ id: content, role: MessageRole.USER, content, files, timestamp: 0 });
    const sent = user('total?', sentFiles([attached('document')]));
    const stored = user('total?', [{ name: 'a', type: 'document', url: '/api/media/med_1', text: 'Total' }]);
    const answer: Message = { id: 'r', role: MessageRole.ASSISTANT, content: '5', timestamp: 0 };
    expect(storedMessage([stored, answer], sent)).toBe(stored);
    expect(storedMessage([user('oi'), answer], sent)).toBeNull();
    expect(storedMessage([user('total?')], sent)).toBeNull();
    expect(storedMessage([], sent)).toBeNull();
  });

  it('formats sizes and durations', () => {
    expect([formatSize(10), formatSize(2048), formatSize(1.5 * MB)]).toEqual(['1 KB', '2 KB', '1.5 MB']);
    expect(formatDuration(64)).toBe('1:04');
  });
});
