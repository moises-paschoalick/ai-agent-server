import { useEffect, useRef, useState } from 'react';

const TYPES = ['audio/webm;codecs=opus', 'audio/mp4', 'audio/ogg;codecs=opus'];
const EXTENSIONS: Record<string, string> = { 'audio/webm': 'webm', 'audio/mp4': 'm4a', 'audio/ogg': 'ogg' };
/** Enough for speech, so a long recording stays below the limit of the files. */
const BITS_PER_SECOND = 48_000;

const refusal = (err: unknown) => {
  const name = err instanceof DOMException ? err.name : '';
  if (name === 'NotAllowedError') return 'The browser denied access to the microphone. Allow it in the site settings to record.';
  if (name === 'NotFoundError') return 'No microphone was found.';
  return 'Could not use the microphone.';
};

/** Records the microphone; `onRecorded` gets the file when it stops, unless it was discarded. */
export function useRecorder(onRecorded: (file: File) => void, onError: (reason: string) => void) {
  /** Seconds recorded; null when not recording. */
  const [seconds, setSeconds] = useState<number | null>(null);
  const recorder = useRef<MediaRecorder | null>(null);
  const starting = useRef(false);
  const mounted = useRef(true);
  const callbacks = useRef({ onRecorded, onError });
  callbacks.current = { onRecorded, onError };

  const isRecording = seconds !== null;
  useEffect(() => {
    if (!isRecording) return;
    const start = Date.now();
    const timer = setInterval(() => setSeconds(Math.floor((Date.now() - start) / 1000)), 250);
    return () => clearInterval(timer);
  }, [isRecording]);

  const end = (keep: boolean) => {
    const current = recorder.current;
    recorder.current = null;
    setSeconds(null);
    if (!current) return;
    if (!keep) current.onstop = null;
    if (current.state !== 'inactive') current.stop();
    current.stream.getTracks().forEach((track) => track.stop());
  };

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
      end(false);
    };
  }, []);

  const start = async () => {
    if (recorder.current || starting.current) return;
    if (!navigator.mediaDevices?.getUserMedia || typeof MediaRecorder === 'undefined') {
      callbacks.current.onError(window.isSecureContext ? 'This browser cannot record audio.' : 'Recording needs HTTPS or localhost.');
      return;
    }
    starting.current = true;
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      if (!mounted.current) {
        stream.getTracks().forEach((track) => track.stop());
        return;
      }
      const mimeType = TYPES.find((t) => MediaRecorder.isTypeSupported(t));
      const current = new MediaRecorder(stream, { mimeType, audioBitsPerSecond: BITS_PER_SECOND });
      const pieces: Blob[] = [];
      current.ondataavailable = (e) => pieces.push(e.data);
      current.onstop = () => {
        const type = (current.mimeType || 'audio/webm').split(';')[0];
        const time = new Date().toTimeString().slice(0, 8).replace(/:/g, '-');
        callbacks.current.onRecorded(new File(pieces, `recording-${time}.${EXTENSIONS[type] ?? 'webm'}`, { type }));
      };
      // The microphone was unplugged or its permission removed: what was recorded is kept
      stream.getTracks().forEach((track) => { track.onended = () => end(true); });
      current.start();
      recorder.current = current;
      setSeconds(0);
    } catch (err) {
      callbacks.current.onError(refusal(err));
    } finally {
      starting.current = false;
    }
  };

  return { seconds, start, stop: () => end(true), discard: () => end(false) };
}
