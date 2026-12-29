import { describe, expect, it } from 'vitest';
import {
  FALLBACK_AUDIO_MODELS,
  TRANSCRIPTION_MODELS,
  audioOptions,
  channelBody,
  embedSnippet,
  isLocalOrigin,
  parseNumbers,
  starterPrompts,
  webChatUrl,
  webhookState,
  mediaLabel,
  refreshMessages,
  stepsOf,
  toChannelForm,
  toFlow,
  toneOf,
} from './flow';
import type { Channel, ChannelMessage } from '../types';

const channel: Channel = {
  id: 'chn_1', type: 'telegram', whatsapp: null, name: 'Atendimento', bot: { id: 1, username: 'teste_bot' }, bot_token_hint: '123456…WXYZ', assistant_id: 'asst_1', required_group_id: null,
  refusal_text: 'recusa', failure_text: 'falha', send_failure_text: true, typing: true, transcription_model: null, image_model: null, read_pdf: false, keep_files: false, audio_reply: 'never',
  speech_model: null, speech_voice: null, welcome_text: null, starter_prompts: [], quick_replies: false,
  allowed_origins: [], block_bots: false, messages_per_minute_per_ip: null, messages_per_hour_per_visitor: null, messages_per_day: null, active: true, connection: { status: 'connected', error: null },
};

const message = (id: string, inbound: string, run: string | null, output: string, runError: string | null = null): ChannelMessage => ({
  id, created_at: 1, contact: { id: '7', name: 'Ana' }, text: 'oi', media: null, thread_id: null, message: { status: inbound, error: null },
  run: { id: null, status: run, error: runError, tool_calls: [] }, output: { status: output, error: null }, audio: null, can_cancel: false, can_retry: false,
});

const states = (m: ChannelMessage | null) => toFlow(channel, 'Bot', m).nodes.map((n) => n.data.status);
const travelled = (m: ChannelMessage | null) => toFlow(channel, 'Bot', m).edges.map((e) => e.style?.stroke === '#10b981');

describe('flow', () => {
  it('has three fixed steps, and only the configuration without a message', () => {
    const flow = toFlow({ ...channel, required_group_id: '-100' }, 'Bot', null);
    expect(flow.nodes.map((n) => n.data.title)).toEqual(['1. Message', '2. Run', '3. Output']);
    expect(flow.edges.map((e) => [e.source, e.target])).toEqual([['message', 'run'], ['run', 'output']]);
    expect(states(null)).toEqual([null, null, null]);
    expect(travelled(null)).toEqual([false, false]);
    expect(flow.nodes[0].data.lines).toContain('Only members of -100');
    expect(flow.nodes[0].data.lines).toContain('Shows "typing…"');
    expect(toFlow({ ...channel, typing: false }, 'Bot', null).nodes[0].data.lines).toContain('Does not show "typing…"');
    expect(flow.nodes[1].data.lines).toContain('Bot');
    expect(toFlow(channel, null, null).nodes[1].data.lines[0]).toContain('asst_1');
  });

  it('says when the contact gets no failure text, and keeps the text in the form', () => {
    const off = { ...channel, send_failure_text: false };
    expect(toFlow(channel, 'Bot', null).nodes[2].data.lines).toContain('Without one: "falha"');
    expect(toFlow(off, 'Bot', null).nodes[2].data.lines).toContain('Without one: sends nothing');
    expect(channelBody(toChannelForm(off, null))).toMatchObject({ send_failure_text: false, failure_text: 'falha' });
    expect(toChannelForm(null, null).sendFailureText).toBe(true);
    expect(toneOf('notice_skipped')).toBe('error');
  });

  it('shows how far the message went', () => {
    const running = message('1', 'accepted', 'in_progress', 'pending');
    expect(states(running)).toEqual(['accepted', 'in_progress', 'pending']);
    expect(travelled(running)).toEqual([true, false]);
    expect(toFlow(channel, 'Bot', running).edges[0].animated).toBe(true);

    expect(states(message('1', 'rejected', null, 'notice_sent'))).toEqual(['rejected', 'skipped', 'notice_sent']);
    expect(travelled(message('1', 'rejected', null, 'notice_sent'))).toEqual([false, false]);
    expect(states(message('1', 'accepted', 'failed', 'notice_sent'))).toEqual(['accepted', 'failed', 'notice_sent']);
    expect(states(message('1', 'accepted', 'completed', 'failed'))).toEqual(['accepted', 'completed', 'failed']);
    expect(travelled(message('1', 'accepted', 'completed', 'failed'))).toEqual([true, true]);
  });

  it('a run that does not exist is pending, failed or skipped', () => {
    expect(stepsOf(message('1', 'queued', null, 'pending')).run.status).toBe('pending');
    expect(stepsOf(message('1', 'accepted', null, 'notice_sent', 'No assistant found')).run).toEqual({ status: 'failed', error: 'No assistant found' });
    expect(stepsOf(message('1', 'cancelled', null, 'notice_sent')).run.status).toBe('skipped');
    expect([toneOf('sent'), toneOf('queued'), toneOf('expired'), toneOf('pending'), toneOf(null)]).toEqual(['ok', 'active', 'error', 'idle', 'idle']);
  });

  it('shows which media the channel reads and answers with', () => {
    const lines = (patch: Partial<Channel>) => toFlow({ ...channel, ...patch }, 'Bot', null).nodes.flatMap((n) => n.data.lines);
    expect(lines({})).toEqual(expect.arrayContaining(['Reads only text', 'Answers in text']));
    expect(lines({ transcription_model: 'openai:a' })).toContain('Reads text and audio');
    expect(lines({ image_model: 'openai:b' })).toContain('Reads text and images');
    expect(lines({ transcription_model: 'openai:a', image_model: 'openai:b', read_pdf: true, keep_files: true }))
      .toEqual(expect.arrayContaining(['Reads text, audio, images and PDF', 'Keeps the files received']));
    expect(lines({ transcription_model: 'openai:a', image_model: 'openai:b', audio_reply: 'always' }))
      .toEqual(expect.arrayContaining(['Reads text, audio and images', 'Answers in text and audio']));
  });

  it('names the media of a message and waits while it is read', () => {
    const m = message('1', 'reading', null, 'pending');
    expect(mediaLabel(m)).toBeNull();
    expect(mediaLabel({ ...m, media: { type: 'audio', duration: 64, name: null, url: null } })).toBe('Audio 1:04');
    expect(mediaLabel({ ...m, media: { type: 'image', duration: null, name: null, url: null } })).toBe('Image');
    expect(mediaLabel({ ...m, media: { type: 'document', duration: null, name: 'a.pdf', url: null } })).toBe('PDF');
    expect(stepsOf(m).run.status).toBe('pending');
    expect(toneOf('reading')).toBe('active');
  });

  it('the form turns media on and off', () => {
    const form = toChannelForm({ ...channel, transcription_model: 'openai:a', image_model: 'x:b' }, null);
    expect(channelBody(form)).toMatchObject({ transcription_model: 'openai:a', image_model: 'x:b' });
    expect(channelBody({ ...form, transcriptionModel: null, imageModel: null })).toMatchObject({ transcription_model: null, image_model: null });
    // The suggested voice is only sent when the audio is on: the provider may not be configured
    expect(channelBody(form)).not.toHaveProperty('speech_model');
    expect(channelBody({ ...form, audioReply: 'always', speechVoice: ' nova ' })).toMatchObject({
      audio_reply: 'always', speech_model: 'openai:gpt-4o-mini-tts', speech_voice: 'nova',
    });
  });

  it('refreshing the first page keeps the older messages loaded', () => {
    const m = (id: string, output = 'sent') => message(id, 'accepted', 'completed', output);
    const ids = (l: { items: ChannelMessage[] }) => l.items.map((i) => i.id);
    const current = { items: [m('4'), m('3', 'pending'), m('2'), m('1')], hasMore: false };

    const refreshed = refreshMessages(current, { data: [m('5'), m('4'), m('3')], last_id: '3', has_more: true });
    expect(ids(refreshed)).toEqual(['5', '4', '3', '2', '1']);
    expect(refreshed.items[2].output.status).toBe('sent');
    expect(refreshed.hasMore).toBe(false);
    // A gap between the new page and what was loaded: starts over instead of hiding messages
    expect(refreshMessages(current, { data: [m('9'), m('8')], last_id: '8', has_more: true })).toEqual({ items: [m('9'), m('8')], hasMore: true });
    // Messages deleted with their thread leave the list
    expect(ids(refreshMessages(current, { data: [m('4')], last_id: '4', has_more: false }))).toEqual(['4']);
  });

  it('the form never carries the current token', () => {
    const form = toChannelForm(channel, null);
    expect(form.token).toBe('');
    expect(channelBody(form)).toEqual({
      name: 'Atendimento', assistant_id: 'asst_1', required_group_id: null, refusal_text: 'recusa', failure_text: 'falha', send_failure_text: true, typing: true,
      transcription_model: null, image_model: null, read_pdf: false, keep_files: false, audio_reply: 'never',
    });
    expect(channelBody({ ...form, token: ' 1:a ', groupId: ' -100 ' })).toMatchObject({ bot_token: '1:a', required_group_id: '-100' });
  });
});

describe('WhatsApp', () => {
  const whatsApp: Channel = {
    ...channel, type: 'whatsapp', bot: null, bot_token_hint: null,
    whatsapp: {
      phone_number_id: '106', display_phone: '+55 11 90000-0000', verified_name: 'Loja', access_token_hint: 'EAAt…WXYZ', app_secret_hint: '0123…cdef',
      allowed_numbers: ['5511987654321'], webhook_path: '/public/whatsapp/chn_1/webhook', verify_token: 'abc', verified_at: null, last_event_at: null,
    },
  };

  it('shows the number and who may write in the flow', () => {
    const lines = (c: Channel) => toFlow(c, 'Bot', null).nodes[0].data.lines;
    expect(lines(whatsApp).slice(0, 2)).toEqual(['+55 11 90000-0000', 'Only 1 allowed number']);
    const open = { ...whatsApp, whatsapp: { ...whatsApp.whatsapp!, display_phone: '', allowed_numbers: [] } };
    expect(lines(open).slice(0, 2)).toEqual(['106', 'Anyone can write']);
  });

  it('the form never carries the secrets, and sends only what was typed', () => {
    const form = toChannelForm(whatsApp, null);
    expect(channelBody(form)).toMatchObject({ type: 'whatsapp', phone_number_id: '106', allowed_numbers: ['5511987654321'] });
    for (const field of ['access_token', 'app_secret', 'bot_token', 'required_group_id']) expect(channelBody(form)).not.toHaveProperty(field);
    expect(channelBody({ ...form, token: ' EAA ', appSecret: ' s ' })).toMatchObject({ access_token: 'EAA', app_secret: 's' });
  });

  it('accepts numbers as people write them', () => {
    expect(parseNumbers('+55 (11) 98765-4321\n 5521.99999.0000, ; abc')).toEqual(['5511987654321', '5521999990000', 'abc']);
    expect(parseNumbers(' \n')).toEqual([]);
  });

  it('says whether Meta already called', () => {
    const at = (s: number) => `t${s}`;
    expect(webhookState(whatsApp.whatsapp!, at)).toEqual({ called: false, text: 'waiting for the verification of Meta' });
    expect(webhookState({ ...whatsApp.whatsapp!, verified_at: 1, last_event_at: 2 }, at)).toEqual({ called: true, text: 'verified t1 · last notification t2' });
    expect(webhookState({ ...whatsApp.whatsapp!, last_event_at: 2 }, at).called).toBe(true);
  });

  it('knows the addresses Meta cannot call', () => {
    expect(['http://localhost:3947', 'https://localhost', 'http://example.com'].map(isLocalOrigin)).toEqual([true, true, true]);
    expect(isLocalOrigin('https://example.com')).toBe(false);
  });
});

describe('audio model suggestions', () => {
  it('labels the recommended models and keeps the order', () => {
    expect(
      audioOptions([
        { id: 'openai:best', recommended: true, note: 'Low cost.' },
        { id: 'openai:old', recommended: false, note: '' },
      ]),
    ).toEqual([
      { value: 'openai:best', label: 'Recommended · Low cost.' },
      { value: 'openai:old', label: '' },
    ]);
  });

  it('falls back to the built-in lists, the first recommended', () => {
    expect(FALLBACK_AUDIO_MODELS.transcription[0]).toMatchObject({ id: TRANSCRIPTION_MODELS[0], recommended: true });
    expect(FALLBACK_AUDIO_MODELS.speech.filter((m) => m.recommended)).toHaveLength(1);
  });

  it('shows the published flows of the assistant on the Run node, only when the server has flows', () => {
    const run = (count: number | null) => toFlow(channel, 'Bot', null, count).nodes[1].data.lines;
    expect(run(null)).toEqual(['Bot', 'One thread per contact']);
    expect(run(0)).toContain('No flows');
    expect(run(1)).toContain('1 flow');
    expect(run(2)).toContain('2 flows');
  });

  it('web channel: body only with the chat settings, prompts one per line', () => {
    const web: Channel = { ...channel, type: 'web', bot: null, bot_token_hint: null, welcome_text: 'Oi', starter_prompts: ['Prazo', 'Trocas'], quick_replies: true };
    const form = toChannelForm(web, null);
    expect(form.starterPrompts).toBe('Prazo\nTrocas');
    expect(channelBody({ ...form, starterPrompts: ' Prazo \n\n Trocas\n' })).toEqual({
      type: 'web', name: 'Atendimento', assistant_id: 'asst_1', failure_text: 'falha', welcome_text: 'Oi', starter_prompts: ['Prazo', 'Trocas'], quick_replies: true,
      allowed_origins: [], block_bots: false, messages_per_minute_per_ip: null, messages_per_hour_per_visitor: null, messages_per_day: null,
    });
    expect(channelBody({ ...form, allowedOrigins: 'https://loja.com.br\n\n', blockBots: true, perMinutePerIp: ' 5 ', perDay: '' })).toMatchObject({
      allowed_origins: ['https://loja.com.br'], block_bots: true, messages_per_minute_per_ip: 5, messages_per_day: null,
    });
    expect(starterPrompts('a\n \nb')).toEqual(['a', 'b']);
    expect(toFlow(web, 'Bot', null).nodes[0].data.lines[0]).toBe('Web chat (widget or page)');
  });

  it('web chat links', () => {
    expect(webChatUrl({ id: 'chn_1' }, 'https://x.app')).toBe('https://x.app/public/channels/chn_1/chat');
    expect(embedSnippet({ id: 'chn_1' }, 'https://x.app')).toBe('<script src="https://x.app/public/web-chat.js" data-channel="chn_1" async></script>');
  });

  it('gives only the Run node the names of the flows, and leaves room for its wider box', () => {
    const flows = [{ name: 'buscar_pedido', published: true }, { name: 'status_entrega', published: false }];
    const { nodes } = toFlow(channel, 'Bot', null, 1, flows);
    expect(nodes.map((n) => n.data.flows)).toEqual([undefined, flows, undefined]);
    expect(nodes[2].position.x - nodes[1].position.x).toBeGreaterThan(nodes[1].position.x - nodes[0].position.x);
  });
});
