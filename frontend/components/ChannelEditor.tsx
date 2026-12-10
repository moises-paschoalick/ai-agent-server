import React, { useEffect, useMemo, useState } from 'react';
import { KeyRound } from 'lucide-react';
import Modal from './Modal';
import ContactThreads from './ContactThreads';
import ModelSelect from './ModelSelect';
import { AssistantSummary, AudioReply, Channel, ModelInfo } from '../types';
import { apiService } from '../services/api';
import { ChannelForm, SPEECH_VOICES, Step, audioOptions, channelBody, toChannelForm } from '../services/flow';
import { useAudioModels } from '../hooks/useAudioModels';
import { inCategory } from '../services/mappers';
import { useContactThreads } from '../hooks/useContactThreads';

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
  onOpenThread: (threadId: string) => void;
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

const COST = 'Each use is a paid call to the provider of the model';

const ChannelEditor: React.FC<ChannelEditorProps> = ({ section, channel, assistants, models, onClose, onSaved, onOpenThread }) => {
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
  const shows = (step: Step) => section === 'all' || section === step;

  const contactThreads = useContactThreads(shows('run') && channel ? channel.id : null);
  const changesAssistant = channel !== null && form.assistantId !== channel.assistant_id;

  const imageModels = useMemo(() => models.filter((m) => inCategory(m, 'image') || inCategory(m, 'ocr')), [models]);

  const save = async (e: React.FormEvent) => {
    e.preventDefault();
    if (form.imageModel === '') {
      setError('Choose the model that reads the images.');
      return;
    }
    setIsSaving(true);
    try {
      const body = channelBody(form);
      const saved = channel ? await apiService.updateChannel(channel.id, body) : await apiService.createChannel(body);
      if (!changesAssistant) await contactThreads.save();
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
        {section === 'all' && (
          <Field label="Name">
            <input className={input} value={form.name} onChange={(e) => set({ name: e.target.value })} maxLength={100} required />
          </Field>
        )}
        {shows('message') && (
          <>
            {channel && !replacesToken ? (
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
              hint="The contact sees the bot typing while the assistant prepares the answer."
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
          <ContactThreads channelId={channel.id} state={contactThreads} assistants={assistants} disabled={changesAssistant} onOpenThread={onOpenThread} />
        )}
        {shows('output') && (
          <>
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
            <Field label="Text when there is no answer" hint="Sent when the run fails, is cancelled or expires. Empty uses the default text.">
              <textarea className={input} rows={2} maxLength={4096} value={form.failureText} onChange={(e) => set({ failureText: e.target.value })} />
            </Field>
          </>
        )}
      </form>
    </Modal>
  );
};

export default ChannelEditor;
