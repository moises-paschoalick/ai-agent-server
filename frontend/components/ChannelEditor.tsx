import React, { useEffect, useMemo, useState } from 'react';
import { Check, Copy, ExternalLink, FileUp, Globe, KeyRound, MessageCircle, Plus, Send, Workflow } from 'lucide-react';
import Modal from './Modal';
import ModelSelect from './ModelSelect';
import { AssistantSummary, AudioReply, Channel, ChannelType, ModelInfo } from '../types';
import { apiService } from '../services/api';
import { ChannelForm, SPEECH_VOICES, Step, audioOptions, channelBody, embedSnippet, parseNumbers, starterPrompts, toChannelForm, webChatUrl } from '../services/flow';
import { useAudioModels } from '../hooks/useAudioModels';
import { inCategory } from '../services/mappers';

/** `all` creates or edits the whole channel; a step edits only its fields. */
export type ChannelSection = 'all' | Step;

interface ChannelEditorProps {
  section: ChannelSection | null;
  /** null creates a channel. */
  channel: Channel | null;
  assistants: AssistantSummary[];
  models: ModelInfo[];
  onClose: () => void;
  onSaved: (channel: Channel) => void;
}

const TITLES: Record<ChannelSection, string> = { all: 'Edit channel', message: '1. Message', run: '2. Run', output: '3. Output' };

const input = 'w-full bg-[#212121] border border-[#2d2d2d] rounded-md px-3 py-2 text-sm focus:ring-1 focus:ring-emerald-500 outline-none disabled:opacity-50';

const Field: React.FC<{ label: string; hint?: React.ReactNode; children: React.ReactNode }> = ({ label, hint, children }) => (
  <label className="block">
    <span className="block text-xs font-semibold text-gray-400 uppercase tracking-wider mb-1">{label}</span>
    {children}
    {hint && <span className="block text-xs text-gray-500 mt-1">{hint}</span>}
  </label>
);

const Toggle: React.FC<{ label: string; hint: string; checked: boolean; onChange: (checked: boolean) => void }> = ({ label, hint, checked, onChange }) => (
  <label className="flex items-start gap-3 cursor-pointer">
    <input type="checkbox" checked={checked} onChange={(e) => onChange(e.target.checked)} className="mt-0.5 w-4 h-4 shrink-0 accent-emerald-500" />
    <span>
      <span className="block text-sm text-gray-200">{label}</span>
      <span className="block text-xs text-gray-500">{hint}</span>
    </span>
  </label>
);

/** A text field that suggests values but accepts any. */
type Option = string | { value: string; label: string };

const Suggested: React.FC<{ id: string; options: Option[]; value: string; onChange: (value: string) => void }> = ({ id, options, value, onChange }) => (
  <>
    <input className={`${input} font-mono`} list={id} value={value} onChange={(e) => onChange(e.target.value)} spellCheck={false} required />
    <datalist id={id}>
      {options.map((o) =>
        typeof o === 'string' ? <option key={o} value={o} /> : <option key={o.value} value={o.value} label={o.label || undefined} />,
      )}
    </datalist>
  </>
);

const AUDIO_REPLIES: { id: AudioReply; label: string }[] = [
  { id: 'never', label: 'Never' },
  { id: 'on_audio', label: 'Only to who sends audio' },
  { id: 'always', label: 'Always' },
];

/** `saved`: undefined for a new channel, null when the server cannot read the secret. */
const secretHint = (saved: string | null | undefined, whenNew: string) =>
  saved === undefined ? whenNew : saved === null ? 'The saved one cannot be read: set it again.' : `Saved as ${saved}. Leave empty to keep it.`;

const COST = 'Each use is a paid call to the provider of the model';

const TYPES: { id: ChannelType; label: string; hint: string; icon: React.FC<{ className?: string }> }[] = [
  { id: 'telegram', label: 'Telegram', hint: 'A bot answered by the assistant', icon: Send },
  { id: 'whatsapp', label: 'WhatsApp', hint: 'A WhatsApp Business number', icon: MessageCircle },
  { id: 'web', label: 'Web chat', hint: 'A chat for your site, or a page of its own', icon: Globe },
];

/** The snippet and the page of a saved web channel, with a copy button. */
const EmbedBox: React.FC<{ channel: Channel }> = ({ channel }) => {
  const [copied, setCopied] = useState(false);
  const origin = window.location.origin;
  const snippet = embedSnippet(channel, origin);
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(snippet);
      setCopied(true);
      setTimeout(() => setCopied(false), 1500);
    } catch {
      // clipboard blocked: the text can still be selected by hand
    }
  };
  return (
    <div>
      <span className="block text-xs font-semibold text-gray-400 uppercase tracking-wider mb-1">Embed in your site</span>
      <div className="flex items-start gap-2 bg-[#212121] border border-[#2d2d2d] rounded-md p-2">
        <code className="flex-1 min-w-0 text-xs font-mono text-gray-200 break-all select-all">{snippet}</code>
        <button type="button" onClick={copy} title="Copy" aria-label="Copy the snippet" className="p-1.5 rounded border border-[#3d3d3d] text-gray-300 hover:text-white hover:border-emerald-500/50">
          {copied ? <Check className="w-4 h-4 text-emerald-400" /> : <Copy className="w-4 h-4" />}
        </button>
      </div>
      <span className="block text-xs text-gray-500 mt-1">
        Paste it before <code>&lt;/body&gt;</code>. Options: <code>data-color</code>, <code>data-title</code>, <code>data-open="true"</code>.{' '}
        <a href={webChatUrl(channel, origin)} target="_blank" rel="noreferrer" className="inline-flex items-center gap-0.5 text-sky-400 hover:underline">
          Chat page<ExternalLink className="w-3 h-3" />
        </a>
        {!channel.active && <span className="text-amber-400"> Activate the channel to answer visitors.</span>}
      </span>
    </div>
  );
};

const ChannelEditor: React.FC<ChannelEditorProps> = ({ section, channel, assistants, models, onClose, onSaved }) => {
  const [form, setForm] = useState<ChannelForm>(() => toChannelForm(channel, null));
  const audio = useAudioModels();
  const [error, setError] = useState<string | null>(null);
  const [isSaving, setIsSaving] = useState(false);
  const [replacesToken, setReplacesToken] = useState(false);

  // Only when the form opens: the channel is refreshed every few seconds and must not undo what is being typed
  useEffect(() => {
    if (section) {
      setForm(toChannelForm(channel, assistants[0]?.id ?? null));
      setError(null);
      setReplacesToken(false);
    }
  }, [section, channel?.id]);

  const set = (patch: Partial<ChannelForm>) => setForm((prev) => ({ ...prev, ...patch }));
  const isWhatsApp = form.type === 'whatsapp';
  const shows = (step: Step) => section === 'all' || section === step;


  const imageModels = useMemo(() => models.filter((m) => inCategory(m, 'image') || inCategory(m, 'ocr')), [models]);

  const save = async (e: React.FormEvent) => {
    e.preventDefault();
    if (form.type === 'web' && starterPrompts(form.starterPrompts).length > 6) {
      setError('Use at most 6 starter prompts.');
      return;
    }
    if (form.type !== 'web' && form.imageModel === '') {
      setError('Choose the model that reads the images.');
      return;
    }
    setIsSaving(true);
    try {
      const body = channelBody(form);
      const saved = channel ? await apiService.updateChannel(channel.id, body) : await apiService.createChannel(body);
      onSaved(saved);
    } catch (err) {
      setError(err instanceof Error && err.message ? err.message : 'Failed to save the channel.');
    } finally {
      setIsSaving(false);
    }
  };

  return (
    <Modal
      isOpen={section !== null}
      onClose={onClose}
      title={channel ? TITLES[section ?? 'all'] : 'New channel'}
      footer={
        <div className="flex items-center gap-2">
          <div className="flex-1 min-w-0">{error && <p role="alert" className="text-sm text-red-400">{error}</p>}</div>
          <button type="button" onClick={onClose} className="px-4 py-2 text-sm text-gray-400 hover:text-white">Cancel</button>
          <button type="submit" form="channel-form" disabled={isSaving} className="px-4 py-2 text-sm font-medium rounded-md bg-emerald-600 hover:bg-emerald-500 text-white disabled:opacity-50">
            {isSaving ? 'Saving...' : 'Save'}
          </button>
        </div>
      }
    >
      <form id="channel-form" onSubmit={save} className="space-y-4">
        {section === 'all' && !channel && (
          <div role="radiogroup" aria-label="Channel type" className="grid grid-cols-1 sm:grid-cols-3 gap-2">
            {TYPES.map((t) => {
              const Icon = t.icon;
              const selected = form.type === t.id;
              return (
                <button
                  key={t.id}
                  type="button"
                  role="radio"
                  aria-checked={selected}
                  onClick={() => set({ type: t.id, token: '' })}
                  className={`flex items-start gap-2.5 p-3 rounded-lg border text-left transition ${selected ? 'border-emerald-500 bg-emerald-500/10' : 'border-[#2d2d2d] hover:border-[#3d3d3d]'}`}
                >
                  <Icon className={`w-4 h-4 mt-0.5 shrink-0 ${selected ? 'text-emerald-400' : 'text-gray-400'}`} />
                  <span>
                    <span className="block text-sm text-gray-200">{t.label}</span>
                    <span className="block text-xs text-gray-500">{t.hint}</span>
                  </span>
                </button>
              );
            })}
          </div>
        )}
        {section === 'all' && (
          <Field label="Name">
            <input className={input} value={form.name} onChange={(e) => set({ name: e.target.value })} maxLength={100} required />
          </Field>
        )}
        {shows('message') && form.type === 'web' && (
          <>
            <Field label="Welcome text (optional)" hint="First message the visitor sees, before writing. Markdown is shown formatted.">
              <textarea className={input} rows={2} maxLength={1000} value={form.welcomeText} onChange={(e) => set({ welcomeText: e.target.value })}
                placeholder="Olá! Como posso ajudar?" />
            </Field>
            <Field
              label="Starter prompts"
              hint={`One per line, up to 6 (${starterPrompts(form.starterPrompts).length}/6). Shown as buttons before the first message; a click sends the text.`}
            >
              <textarea className={input} rows={4} value={form.starterPrompts} onChange={(e) => set({ starterPrompts: e.target.value })}
                placeholder={'Qual o prazo de entrega?\nComo faço uma troca?\nFalar com um atendente'} />
            </Field>
            <Toggle
              label="Menu of options"
              hint="The assistant may end an answer with clickable options (generative UI), such as the next steps of a question."
              checked={form.quickReplies}
              onChange={(quickReplies) => set({ quickReplies })}
            />
            <div className="pt-2 border-t border-[#2d2d2d] space-y-4">
              <span className="block text-xs font-semibold text-gray-400 uppercase tracking-wider">Access and limits</span>
              <Field
                label="Allowed sites"
                hint="One per line, scheme and host only: https://loja.com.br or https://*.loja.com.br. Every other site is refused. Empty: only the chat page of this server."
              >
                <textarea className={`${input} font-mono`} rows={2} value={form.allowedOrigins} onChange={(e) => set({ allowedOrigins: e.target.value })}
                  placeholder="https://loja.com.br" spellCheck={false} />
              </Field>
              {form.allowedOrigins.trim() === '' && (
                <p className="text-xs text-amber-400">Add the address of your site, or the chat embedded there will be refused.</p>
              )}
              <Toggle
                label="Browsers only"
                hint="Refuses requests from curl, scripts and crawlers, by the User-Agent. Stops casual abuse; a determined script can fake it."
                checked={form.blockBots}
                onChange={(blockBots) => set({ blockBots })}
              />
              <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
                <Field label="Per IP / minute">
                  <input className={input} type="number" min={1} step={1} value={form.perMinutePerIp} onChange={(e) => set({ perMinutePerIp: e.target.value })} placeholder="Default" />
                </Field>
                <Field label="Per visitor / hour">
                  <input className={input} type="number" min={1} step={1} value={form.perHourPerVisitor} onChange={(e) => set({ perHourPerVisitor: e.target.value })} placeholder="Default" />
                </Field>
                <Field label="Chat / day">
                  <input className={input} type="number" min={1} step={1} value={form.perDay} onChange={(e) => set({ perDay: e.target.value })} placeholder="Default" />
                </Field>
              </div>
              <p className="text-xs text-gray-500">Empty uses the server's defaults (AGENT_WEB_CHAT_*). Over a limit, the visitor is told when to try again.</p>
            </div>
            {channel ? <EmbedBox channel={channel} /> : (
              <p className="text-xs text-gray-500">After saving, the snippet to embed the chat in your site and the link of its page appear here.</p>
            )}
            <p className="text-xs text-amber-400">Every message uses the model: keep the limits low.</p>
          </>
        )}
        {shows('message') && form.type !== 'web' && (
          <>
            {isWhatsApp ? (
              <>
                <Field label="Phone number ID" hint="In Meta's panel, WhatsApp, API Setup. It is the id below the number, not the phone number.">
                  <input className={`${input} font-mono`} inputMode="numeric" value={form.phoneNumberId} onChange={(e) => set({ phoneNumberId: e.target.value })} required />
                </Field>
                <Field label="Access token" hint={secretHint(channel?.whatsapp?.access_token_hint, 'From a system user: the one of API Setup lasts only a few hours. It is stored encrypted.')}>
                  <input className={input} type="password" autoComplete="new-password" value={form.token} onChange={(e) => set({ token: e.target.value })} required={!channel} />
                </Field>
                <Field label="App secret" hint={secretHint(channel?.whatsapp?.app_secret_hint, "In Meta's panel, App settings, Basic. It proves that each message came from Meta. It is stored encrypted.")}>
                  <input className={input} type="password" autoComplete="new-password" value={form.appSecret} onChange={(e) => set({ appSecret: e.target.value })} required={!channel} />
                </Field>
              </>
            ) : channel && !replacesToken ? (
              <div>
                <span className="block text-xs font-semibold text-gray-400 uppercase tracking-wider mb-1">Bot token</span>
                <div className="flex items-center gap-2 bg-[#212121] border border-[#2d2d2d] rounded-md pl-3 pr-1.5 py-1.5">
                  <KeyRound className={`w-4 h-4 shrink-0 ${channel.bot_token_hint ? 'text-emerald-500' : 'text-red-400'}`} />
                  <span className="flex-1 font-mono text-sm text-gray-200">{channel.bot_token_hint ?? 'Cannot be read: set it again'}</span>
                  <button
                    type="button"
                    onClick={() => setReplacesToken(true)}
                    disabled={channel.active}
                    className="px-2.5 py-1 text-xs rounded border border-[#3d3d3d] text-gray-300 hover:text-white hover:border-emerald-500/50 disabled:opacity-40 disabled:pointer-events-none"
                  >
                    Replace
                  </button>
                </div>
                <span className="block text-xs text-gray-500 mt-1">
                  {channel.active ? 'Saved. Deactivate the channel to replace it.' : 'Saved. Only its start and end are shown.'}
                </span>
              </div>
            ) : (
              <Field
                label={channel ? 'New bot token' : 'Bot token'}
                hint={channel ? `Leave empty to keep ${channel.bot_token_hint ?? 'the current one'}.`
                  : 'Create a bot with @BotFather on Telegram and paste its token. It is stored encrypted.'}
              >
                <input
                  className={input}
                  type="password"
                  autoComplete="new-password"
                  value={form.token}
                  onChange={(e) => set({ token: e.target.value })}
                  autoFocus={!!channel}
                  required={!channel}
                />
              </Field>
            )}
            <Toggle
              label='Show "typing…"'
              hint={isWhatsApp ? 'The contact sees it while the assistant prepares the answer. Off, the message is only marked as read.' : 'The contact sees the bot typing while the assistant prepares the answer.'}
              checked={form.typing}
              onChange={(typing) => set({ typing })}
            />
            <Toggle
              label="Understand audio"
              hint="Voice messages and audio files are transcribed, and the assistant gets the text. Off, they are ignored."
              checked={form.transcriptionModel !== null}
              onChange={(on) => set({ transcriptionModel: on ? channel?.transcription_model ?? audio.transcription[0].id : null })}
            />
            {form.transcriptionModel !== null && (
              <div className="pl-7">
                <Field label="Transcription model" hint={`${COST}, which receives the audio. Only OpenAI models (openai:...).`}>
                  <Suggested id="transcription-models" options={audioOptions(audio.transcription)} value={form.transcriptionModel} onChange={(transcriptionModel) => set({ transcriptionModel })} />
                </Field>
              </div>
            )}
            <Toggle
              label="Read images"
              hint="The assistant gets the text in the image and a short description. Off, images are ignored."
              checked={form.imageModel !== null}
              onChange={(on) => set({ imageModel: on ? channel?.image_model ?? '' : null })}
            />
            {form.imageModel !== null && (
              <div className="pl-7">
                <span className="block text-xs font-semibold text-gray-400 uppercase tracking-wider mb-1">Image model</span>
                <ModelSelect models={imageModels} value={form.imageModel} onChange={(imageModel) => set({ imageModel })} className={input} />
                <span className="block text-xs text-gray-500 mt-1">{COST}, which receives the image. The assistant itself does not need to read images.</span>
              </div>
            )}
            <Toggle
              label="Read PDF"
              hint={`The assistant gets the text of the document. Scanned pages are read by the image model${form.imageModel === null ? ': turn on "Read images" to read them too' : ', one paid call per page'}.`}
              checked={form.readPdf}
              onChange={(readPdf) => set({ readPdf })}
            />
            {(form.transcriptionModel !== null || form.imageModel !== null || form.readPdf) && (
              <>
                <Toggle
                  label="Keep the files received"
                  hint="To listen to or see the original here. Off, only the text is kept."
                  checked={form.keepFiles}
                  onChange={(keepFiles) => set({ keepFiles })}
                />
                {form.keepFiles && (
                  <p className="pl-7 text-xs text-amber-400">
                    The files of the contacts stay in the database until their messages are deleted, by default after 30 days.
                  </p>
                )}
              </>
            )}
            {isWhatsApp ? (
              <>
                <Field label="Allowed numbers (optional)" hint="One per line, with the country code, such as +55 11 98765-4321. Who hides the number is not answered when there is a list.">
                  <textarea className={`${input} font-mono`} rows={3} value={form.allowedNumbers} onChange={(e) => set({ allowedNumbers: e.target.value })} />
                </Field>
                {parseNumbers(form.allowedNumbers).length === 0 ? (
                  <p className="text-xs text-amber-400">Without a list, anyone who writes to the number is answered, and every message uses the model.</p>
                ) : (
                  <Field label="Text for who is not on the list" hint="Empty uses the default text.">
                    <textarea className={input} rows={2} maxLength={4096} value={form.refusalText} onChange={(e) => set({ refusalText: e.target.value })} />
                  </Field>
                )}
              </>
            ) : (
              <>
                <Field label="Required group (optional)" hint="Telegram group id, such as -1001234567890, or @name. The bot must be an administrator of the group.">
                  <input className={input} value={form.groupId} onChange={(e) => set({ groupId: e.target.value })} />
                </Field>
                {form.groupId.trim() === '' ? (
                  <p className="text-xs text-amber-400">Without a group, anyone who finds the bot is answered, and every message uses the model.</p>
                ) : (
                  <Field label="Text for who is not in the group" hint="Empty uses the default text.">
                    <textarea className={input} rows={2} maxLength={4096} value={form.refusalText} onChange={(e) => set({ refusalText: e.target.value })} />
                  </Field>
                )}
              </>
            )}
          </>
        )}
        {shows('run') && (
          <Field label="Assistant" hint={channel ? 'Changing it starts a new conversation with each contact; the old ones are kept.' : 'Model, instructions and tools are edited in the assistant.'}>
            <select className={input} value={form.assistantId} onChange={(e) => set({ assistantId: e.target.value })} required>
              {!assistants.some((a) => a.id === form.assistantId) && (
                <option value={form.assistantId}>{form.assistantId ? `Not found: ${form.assistantId}` : 'Choose an assistant'}</option>
              )}
              {assistants.map((a) => (
                <option key={a.id} value={a.id}>{a.name ?? '(unnamed)'} · {a.model}</option>
              ))}
            </select>
          </Field>
        )}
        {shows('run') && channel && (
          <p className="text-xs text-gray-500">Flows, databases and the thread of each contact are edited in the Run step of the channel.</p>
        )}
        {shows('output') && (
          <>
            {form.type !== 'web' && (<>
            <Field label="Answer in audio" hint="The text is always sent; the voice message goes after it. Answers over 4096 characters go only as text.">
              <select className={input} value={form.audioReply} onChange={(e) => set({ audioReply: e.target.value as AudioReply })}>
                {AUDIO_REPLIES.map((r) => <option key={r.id} value={r.id}>{r.label}</option>)}
              </select>
            </Field>
            {form.audioReply !== 'never' && (
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                <Field label="Voice model" hint={`${COST}, which receives the answer. Only OpenAI models (openai:...).`}>
                  <Suggested id="speech-models" options={audioOptions(audio.speech)} value={form.speechModel} onChange={(speechModel) => set({ speechModel })} />
                </Field>
                <Field label="Voice">
                  <Suggested id="speech-voices" options={SPEECH_VOICES} value={form.speechVoice} onChange={(speechVoice) => set({ speechVoice })} />
                </Field>
              </div>
            )}
            <Toggle
              label="Tell the contact when there is no answer"
              hint="When the run fails, is stopped or expires. Off, the contact gets nothing."
              checked={form.sendFailureText}
              onChange={(sendFailureText) => set({ sendFailureText })}
            />
            </>)}
            <Field label="Text when there is no answer" hint={form.type === 'web' ? 'Shown to the visitor when the run fails, is stopped or expires. Empty uses the default text.' : 'Empty uses the default text.'}>
              <textarea className={`${input} disabled:opacity-50`} disabled={form.type !== 'web' && !form.sendFailureText} rows={2} maxLength={4096} value={form.failureText} onChange={(e) => set({ failureText: e.target.value })} />
            </Field>
          </>
        )}
      </form>
    </Modal>
  );
};

export default ChannelEditor;
