import { Message, MessageFile, MessageRole } from '../types';
import { checkImage } from './mappers';

export type AttachmentKind = 'image' | 'audio' | 'document';

/** A file waiting in the message box; `data` is its data URL. */
export interface Attachment {
  id: string;
  kind: AttachmentKind;
  name: string;
  size: number;
  data: string;
}

/** Models that read the files of the chat, as "provider:model"; empty when not chosen. */
export interface ReadingModels {
  transcription: string;
  image: string;
}

const MB = 1024 * 1024;
/** Limits of one message (the backend checks the same). */
export const MAX_FILES = 4;
const MAX_AUDIO_BYTES = 20 * MB;
const MAX_PDF_BYTES = 10 * MB;
const MAX_TOTAL_BYTES = 20 * MB;

const AUDIO_NAME = /\.(mp3|m4a|mp4|ogg|oga|opus|wav|webm|flac)$/i;
/** For the file picker. */
export const ACCEPTED = 'image/png,image/jpeg,image/webp,image/gif,application/pdf,.pdf,audio/*,.mp3,.m4a,.ogg,.oga,.opus,.wav,.webm,.flac';

/** What the file is, or null when it cannot be attached. Systems disagree on audio types, so the name counts too. */
export function kindOf(file: { type: string; name: string }): AttachmentKind | null {
  if (file.type.startsWith('image/')) return 'image';
  if (file.type === 'application/pdf' || /\.pdf$/i.test(file.name)) return 'document';
  return file.type.startsWith('audio/') || AUDIO_NAME.test(file.name) ? 'audio' : null;
}

/** Why this file cannot join the ones already attached, or null when it can. */
export function checkFile(file: { type: string; name: string; size: number }, attached: Pick<Attachment, 'kind' | 'size'>[]): string | null {
  const kind = kindOf(file);
  if (!kind) return `${file.name}: only images, PDF and audio can be attached.`;
  const images = attached.filter((a) => a.kind === 'image').length;
  if (kind === 'image') {
    const reason = checkImage(file, images);
    if (reason) return reason;
  } else {
    if (attached.length - images >= MAX_FILES) return `At most ${MAX_FILES} audio and PDF files per message.`;
    if (file.size === 0) return `${file.name} is empty.`;
    if (kind === 'document' && file.size > MAX_PDF_BYTES) return 'Each PDF must be at most 10 MB.';
    if (kind === 'audio' && file.size > MAX_AUDIO_BYTES) return 'Each audio must be at most 20 MB.';
  }
  const hasFiles = kind !== 'image' || attached.length > images;
  return hasFiles && attached.reduce((sum, a) => sum + a.size, file.size) > MAX_TOTAL_BYTES
    ? 'The files of a message must have at most 20 MB in total.' : null;
}

export function formatSize(bytes: number): string {
  return bytes < MB ? `${Math.max(1, Math.round(bytes / 1024))} KB` : `${(bytes / MB).toFixed(1)} MB`;
}

/** 64 → "1:04". */
export function formatDuration(seconds: number): string {
  return `${Math.floor(seconds / 60)}:${String(Math.floor(seconds % 60)).padStart(2, '0')}`;
}

/** The part of the POST /chat body for these attachments; empty without files, so other messages are sent as before. */
export function attachmentsBody(attachments: Attachment[], models: ReadingModels): Record<string, unknown> {
  const images = attachments.filter((a) => a.kind === 'image').map((a) => a.data);
  const files = attachments.filter((a) => a.kind !== 'image').map(({ name, data }) => ({ name, data }));
  return {
    ...(images.length ? { images } : {}),
    ...(files.length ? {
      files,
      ...(models.transcription.trim() ? { transcription_model: models.transcription.trim() } : {}),
      ...(models.image ? { image_model: models.image } : {}),
    } : {}),
  };
}

/** Files of a message just sent: without an address or text until the server answers. */
export function sentFiles(attachments: Attachment[]): MessageFile[] | undefined {
  const files = attachments.flatMap((a) => (a.kind === 'image' ? [] : [{ name: a.name, type: a.kind, url: null, text: null }]));
  return files.length ? files : undefined;
}

/** The last user message of the history when it is the one just sent, with its files as stored; otherwise it was not stored. */
export function storedMessage(history: Message[], sent: Message): Message | null {
  const last = [...history].reverse().find((m) => m.role === MessageRole.USER);
  return last && last.content === sent.content && (last.files?.length ?? 0) === (sent.files?.length ?? 0) ? last : null;
}

const MODELS_KEY = 'agentServer.readingModels';

export function loadReadingModels(): ReadingModels {
  try {
    const saved = JSON.parse(localStorage.getItem(MODELS_KEY) ?? '{}');
    return { transcription: String(saved?.transcription ?? ''), image: String(saved?.image ?? '') };
  } catch {
    return { transcription: '', image: '' };
  }
}

export function saveReadingModels(models: ReadingModels) {
  try {
    localStorage.setItem(MODELS_KEY, JSON.stringify(models));
  } catch {
    // storage blocked: the choice lasts until the page reloads
  }
}
