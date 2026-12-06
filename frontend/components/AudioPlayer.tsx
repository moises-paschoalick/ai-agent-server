import React, { useEffect, useRef, useState } from 'react';
import { Loader2, Play } from 'lucide-react';

/**
 * Plays an audio, downloaded whole on the first click: the server has no partial downloads, which moving along
 * the audio would need.
 */
const AudioPlayer: React.FC<{ src: string }> = ({ src }) => {
  const [local, setLocal] = useState<string | null>(null);
  const [state, setState] = useState<'idle' | 'loading' | 'failed'>('idle');
  const player = useRef<HTMLAudioElement>(null);
  const measuring = useRef(false);

  useEffect(() => () => { if (local) URL.revokeObjectURL(local); }, [local]);

  const load = async () => {
    setState('loading');
    try {
      const response = await fetch(src);
      if (!response.ok) throw new Error(String(response.status));
      setLocal(URL.createObjectURL(await response.blob()));
      setState('idle');
    } catch {
      setState('failed');
    }
  };

  const play = () => { player.current?.play().catch(() => undefined); };

  /** Browser recordings do not say how long they are until their end is reached. */
  const measure = () => {
    const audio = player.current!;
    if (audio.duration === Infinity) {
      measuring.current = true;
      audio.currentTime = 1e9;
    } else {
      play();
    }
  };
  const measured = () => {
    if (measuring.current) {
      measuring.current = false;
      player.current!.currentTime = 0;
      play();
    }
  };

  if (local) return <audio ref={player} src={local} controls onLoadedMetadata={measure} onSeeked={measured} className="h-9 w-64 max-w-full" />;
  return (
    <button
      type="button"
      onClick={load}
      disabled={state === 'loading'}
      className="inline-flex items-center gap-1.5 px-2.5 py-1 text-xs rounded border border-[#3d3d3d] text-gray-200 hover:text-white hover:border-emerald-500/50"
    >
      {state === 'loading' ? <Loader2 className="w-3.5 h-3.5 animate-spin" /> : <Play className="w-3.5 h-3.5" />}
      {state === 'failed' ? 'Could not load the audio. Try again' : 'Play'}
    </button>
  );
};

export default AudioPlayer;
