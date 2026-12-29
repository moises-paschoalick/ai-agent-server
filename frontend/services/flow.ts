import type { Edge, Node } from '@xyflow/react';
import { formatDuration } from './files';
import type { AudioModel, AudioModels, AudioReply, Channel, ChannelMessage, ChannelMessagePage, ChannelType, WhatsAppChannel } from '../types';

export type Step = 'message' | 'run' | 'output';
export type Tone = 'ok' | 'active' | 'error' | 'idle';

export type StepNode = Node<
  {
    step: Step;
    title: string;
    /** How the step is configured, one line each. */
    lines: string[];
    /** State of the selected message in this step; null without one. */
    status: string | null;
    error: string | null;
    /** Run only: the flows the assistant declares, by tool name; null when the server has flows turned off. */
    flows?: { name: string; published: boolean }[] | null;
  },
  'step'
>;

const OK = ['accepted', 'completed', 'sent', 'connected'];
const ACTIVE = ['queued', 'reading', 'in_progress', 'requires_action', 'cancelling', 'sending', 'connecting'];
const ERROR = ['failed', 'rejected', 'cancelled', 'expired', 'incomplete', 'notice_sent', 'notice_skipped', 'error'];

export function toneOf(status: string | null): Tone {
  if (!status) return 'idle';
  if (OK.includes(status)) return 'ok';
  if (ACTIVE.includes(status)) return 'active';
  return ERROR.includes(status) ? 'error' : 'idle';
}

/** Status of each step as shown; a message refused in step 1 has no run, and a run may fail to be created. */
export function stepsOf(m: ChannelMessage): Record<Step, { status: string; error: string | null }> {
  const noRun = m.run.error ? 'failed' : ['queued', 'reading', 'accepted'].includes(m.message.status) ? 'pending' : 'skipped';
  return {
    message: m.message,
    run: { status: m.run.status ?? noRun, error: m.run.error },
    output: m.output,
  };
}

/** "Audio 0:04", "Image" or "PDF"; null for a text message. */
export function mediaLabel(m: ChannelMessage): string | null {
  if (!m.media) return null;
  if (m.media.type === 'image') return 'Image';
  if (m.media.type === 'document') return 'PDF';
  const s = m.media.duration;
  return s === null ? 'Audio' : `Audio ${formatDuration(s)}`;
}

/** How people find the channel: the bot, the phone number or the web chat. */
export const channelHandle = (c: Channel): string =>
  c.type === 'web' ? 'Web chat' : c.whatsapp ? c.whatsapp.display_phone || c.whatsapp.phone_number_id : `@${c.bot?.username ?? ''}`;

const accessLine = (c: Channel): string => {
  if (!c.whatsapp) return c.required_group_id ? `Only members of ${c.required_group_id}` : 'Anyone can write';
  const count = c.whatsapp.allowed_numbers.length;
  return count === 0 ? 'Anyone can write' : `Only ${count} allowed ${count === 1 ? 'number' : 'numbers'}`;
};

const sitesLine = (c: Channel): string =>
  c.allowed_origins.length === 0 ? 'Only on its chat page' : `Chat page and ${c.allowed_origins.length === 1 ? c.allowed_origins[0].replace(/^https?:\/\//, '') : `${c.allowed_origins.length} sites`}`;

const time = (seconds: number) => new Date(seconds * 1000).toLocaleString();

/** Whether Meta already called the webhook, and when. */
export function webhookState(w: WhatsAppChannel, format: (seconds: number) => string = time): { called: boolean; text: string } {
  const parts = [w.verified_at !== null && `verified ${format(w.verified_at)}`, w.last_event_at !== null && `last notification ${format(w.last_event_at)}`]
    .filter(Boolean);
  return parts.length ? { called: true, text: parts.join(' · ') } : { called: false, text: 'waiting for the verification of Meta' };
}

/** Addresses Meta cannot call. */
export const isLocalOrigin = (origin: string): boolean => !origin.startsWith('https://') || /^https:\/\/(localhost|127\.|\[::1\])/.test(origin);

/** One number per line, or separated by commas; "+55 (11) 98765-4321" becomes 5511987654321. */
export const parseNumbers = (text: string): string[] =>
  text.split(/[\n,;]+/).map((n) => n.replace(/[\s()+.-]/g, '')).filter(Boolean);

const readsLine = (c: Channel) => {
  const media = [c.transcription_model && 'audio', c.image_model && 'images', c.read_pdf && 'PDF'].filter(Boolean);
  return media.length ? `Reads ${['text', ...media.slice(0, -1)].join(', ')} and ${media[media.length - 1]}` : 'Reads only text';
};

const ANSWERS: Record<AudioReply, string> = {
  never: 'Answers in text',
  on_audio: 'Answers audio with text and audio',
  always: 'Answers in text and audio',
};

/** "No flows", "1 flow", "2 flows". */
export const flowsLine = (count: number) => (count === 0 ? 'No flows' : count === 1 ? '1 flow' : `${count} flows`);

/**
 * The fixed flow of a channel, with the path of the selected message, if any. `flowCount`: published flows the
 * assistant declares; null when the server has flows turned off, and the line is not shown.
 */
export function toFlow(channel: Channel, assistantName: string | null, message: ChannelMessage | null,
                       flowCount: number | null = null,
                       flows: { name: string; published: boolean }[] | null = null): { nodes: StepNode[]; edges: Edge[] } {
  const steps = message && stepsOf(message);
  const node = (step: Step, index: number, title: string, lines: string[]): StepNode => ({
    id: step,
    type: 'step',
    // The Run node is wider: Output goes a bit further right
    position: { x: index === 2 ? 720 : index * 340, y: 0 },
    data: { step, title, lines, status: steps?.[step].status ?? null, error: steps?.[step].error ?? null,
      ...(step === 'run' ? { flows } : {}) },
  });
  const edge = (source: Step, target: Step, travelled: boolean, moving: boolean): Edge => ({
    id: `${source}-${target}`,
    source,
    target,
    animated: moving,
    focusable: false,
    style: { stroke: travelled ? '#10b981' : '#4b5563', strokeWidth: travelled ? 2.5 : 1.5 },
  });
  const reachedRun = steps?.message.status === 'accepted';
  const reachedOutput = reachedRun && steps?.output.status !== 'pending';
  return {
    nodes: [
      node('message', 0, '1. Message', channel.type === 'web' ? [
        'Web chat (widget or page)',
        sitesLine(channel),
        channel.starter_prompts.length ? `${channel.starter_prompts.length} starter prompt${channel.starter_prompts.length === 1 ? '' : 's'}` : 'No starter prompts',
        'One message at a time per visitor',
      ] : [
        channelHandle(channel),
        accessLine(channel),
        readsLine(channel),
        ...(channel.keep_files ? ['Keeps the files received'] : []),
        channel.typing ? 'Shows "typing…"' : 'Does not show "typing…"',
      ]),
      { ...node('run', 1, '2. Run', [
        assistantName ?? `Assistant not found: ${channel.assistant_id}`,
        'One thread per contact',
        ...(flowCount === null ? [] : [flowsLine(flowCount)]),
      ]), position: { x: 320, y: -14 } },
      node('output', 2, '3. Output', channel.type === 'web'
        ? [channel.quick_replies ? 'Text, with a menu of options when useful' : 'Text (markdown)', `Without one: "${channel.failure_text}"`]
        : [ANSWERS[channel.audio_reply], channel.send_failure_text ? `Without one: "${channel.failure_text}"` : 'Without one: sends nothing']),
    ],
    edges: [
      edge('message', 'run', reachedRun, reachedRun && toneOf(steps!.run.status) === 'active'),
      edge('run', 'output', !!reachedOutput, steps?.output.status === 'sending'),
    ],
  };
}

export interface LoadedMessages {
  items: ChannelMessage[];
  hasMore: boolean;
}

/** The refreshed first page, keeping the older messages already loaded below it. */
export function refreshMessages(current: LoadedMessages, first: ChannelMessagePage): LoadedMessages {
  const last = first.has_more ? current.items.findIndex((m) => m.id === first.last_id) : -1;
  const older = last < 0 ? [] : current.items.slice(last + 1);
  return older.length ? { items: [...first.data, ...older], hasMore: current.hasMore } : { items: first.data, hasMore: first.has_more };
}

/** Up to 6 starter prompts, one per line; empty lines are dropped. */
export function starterPrompts(text: string): string[] {
  return lines(text);
}

/** Non-empty lines, trimmed. */
export function lines(text: string): string[] {
  return text.split('\n').map((l) => l.trim()).filter(Boolean);
}

/** Empty: the server's default (null). The server refuses anything but a whole number from 1. */
export function limitValue(text: string): number | null {
  const trimmed = text.trim();
  return trimmed === '' ? null : Number(trimmed);
}

/** Body of the channel form: an empty secret is not sent, so the current one is kept. */
export function channelBody(form: ChannelForm): Record<string, unknown> {
  if (form.type === 'web') {
    return {
      type: 'web',
      name: form.name.trim(),
      assistant_id: form.assistantId,
      failure_text: form.failureText,
      welcome_text: form.welcomeText.trim() || null,
      starter_prompts: starterPrompts(form.starterPrompts),
      quick_replies: form.quickReplies,
      allowed_origins: lines(form.allowedOrigins),
      block_bots: form.blockBots,
      messages_per_minute_per_ip: limitValue(form.perMinutePerIp),
      messages_per_hour_per_visitor: limitValue(form.perHourPerVisitor),
      messages_per_day: limitValue(form.perDay),
    };
  }
  return {
    name: form.name.trim(),
    assistant_id: form.assistantId,
    refusal_text: form.refusalText,
    failure_text: form.failureText,
    send_failure_text: form.sendFailureText,
    typing: form.typing,
    transcription_model: form.transcriptionModel?.trim() || null,
    image_model: form.imageModel || null,
    read_pdf: form.readPdf,
    keep_files: form.keepFiles,
    audio_reply: form.audioReply,
    ...(form.audioReply === 'never' ? {} : { speech_model: form.speechModel.trim(), speech_voice: form.speechVoice.trim() }),
    ...(form.type === 'whatsapp'
      ? {
          type: 'whatsapp',
          phone_number_id: form.phoneNumberId.trim(),
          allowed_numbers: parseNumbers(form.allowedNumbers),
          ...(form.token.trim() ? { access_token: form.token.trim() } : {}),
          ...(form.appSecret.trim() ? { app_secret: form.appSecret.trim() } : {}),
        }
      : {
          required_group_id: form.groupId.trim() || null,
          ...(form.token.trim() ? { bot_token: form.token.trim() } : {}),
        }),
  };
}

export interface ChannelForm {
  type: ChannelType;
  name: string;
  /** Of the bot, or the access token of Meta. */
  token: string;
  phoneNumberId: string;
  appSecret: string;
  /** As typed: see parseNumbers. */
  allowedNumbers: string;
  assistantId: string;
  groupId: string;
  refusalText: string;
  failureText: string;
  sendFailureText: boolean;
  typing: boolean;
  /** null: off. Empty: on, with the model still to be chosen. */
  transcriptionModel: string | null;
  imageModel: string | null;
  readPdf: boolean;
  keepFiles: boolean;
  audioReply: AudioReply;
  speechModel: string;
  speechVoice: string;
  /** Web chat only. */
  welcomeText: string;
  /** One per line. */
  starterPrompts: string;
  quickReplies: boolean;
  /** One per line. */
  allowedOrigins: string;
  blockBots: boolean;
  /** Empty: the server's default. */
  perMinutePerIp: string;
  perHourPerVisitor: string;
  perDay: string;
}

/** Suggestions only: GET /v1/models does not list audio models, and any name can be typed. */
export const TRANSCRIPTION_MODELS = ['openai:gpt-4o-mini-transcribe', 'openai:gpt-4o-transcribe', 'openai:whisper-1'];
export const SPEECH_MODELS = ['openai:gpt-4o-mini-tts', 'openai:tts-1', 'openai:tts-1-hd'];
/** Used until GET /models/audio answers, or when it fails: the first of each list is the recommended one. */
export const FALLBACK_AUDIO_MODELS: AudioModels = {
  transcription: TRANSCRIPTION_MODELS.map((id, i) => ({ id, recommended: i === 0, note: '' })),
  speech: SPEECH_MODELS.map((id, i) => ({ id, recommended: i === 0, note: '' })),
};

/** Datalist options: the id, labelled "Recommended" and the note. */
export function audioOptions(models: AudioModel[]): { value: string; label: string }[] {
  return models.map((m) => ({
    value: m.id,
    label: [m.recommended ? 'Recommended' : '', m.note].filter(Boolean).join(' · '),
  }));
}

export const SPEECH_VOICES = ['alloy', 'ash', 'coral', 'echo', 'fable', 'nova', 'onyx', 'sage', 'shimmer'];

export function toChannelForm(channel: Channel | null, assistantId: string | null): ChannelForm {
  return {
    type: channel?.type ?? 'telegram',
    name: channel?.name ?? '',
    token: '',
    phoneNumberId: channel?.whatsapp?.phone_number_id ?? '',
    appSecret: '',
    allowedNumbers: channel?.whatsapp?.allowed_numbers.join('\n') ?? '',
    assistantId: channel?.assistant_id ?? assistantId ?? '',
    groupId: channel?.required_group_id ?? '',
    refusalText: channel?.refusal_text ?? '',
    failureText: channel?.failure_text ?? '',
    sendFailureText: channel?.send_failure_text ?? true,
    typing: channel?.typing ?? true,
    transcriptionModel: channel?.transcription_model ?? null,
    imageModel: channel?.image_model ?? null,
    readPdf: channel?.read_pdf ?? false,
    keepFiles: channel?.keep_files ?? false,
    audioReply: channel?.audio_reply ?? 'never',
    speechModel: channel?.speech_model ?? SPEECH_MODELS[0],
    speechVoice: channel?.speech_voice ?? SPEECH_VOICES[0],
    welcomeText: channel?.welcome_text ?? '',
    starterPrompts: (channel?.starter_prompts ?? []).join('\n'),
    quickReplies: channel?.quick_replies ?? true,
    allowedOrigins: (channel?.allowed_origins ?? []).join('\n'),
    blockBots: channel?.block_bots ?? false,
    perMinutePerIp: channel?.messages_per_minute_per_ip?.toString() ?? '',
    perHourPerVisitor: channel?.messages_per_hour_per_visitor?.toString() ?? '',
    perDay: channel?.messages_per_day?.toString() ?? '',
  };
}

/** Public page of a web channel's chat, on the origin that serves this playground (nginx sends /public to the backend). */
export function webChatUrl(channel: Pick<Channel, 'id'>, origin: string): string {
  return `${origin}/public/channels/${encodeURIComponent(channel.id)}/chat`;
}

/** What a site pastes before </body> to get the floating chat. */
export function embedSnippet(channel: Pick<Channel, 'id'>, origin: string): string {
  return `<script src="${origin}/public/web-chat.js" data-channel="${channel.id}" async></script>`;
}
