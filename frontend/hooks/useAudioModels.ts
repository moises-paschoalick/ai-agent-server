import { useEffect, useState } from 'react';
import { apiService } from '../services/api';
import { FALLBACK_AUDIO_MODELS } from '../services/flow';
import type { AudioModels } from '../types';

let loaded: Promise<AudioModels> | null = null;

/** Curated audio models, read once per page; the built-in list until then, or when the request fails. */
export function useAudioModels(): AudioModels {
  const [models, setModels] = useState<AudioModels>(FALLBACK_AUDIO_MODELS);
  useEffect(() => {
    let alive = true;
    loaded ??= apiService.listAudioModels().catch(() => {
      loaded = null;
      return FALLBACK_AUDIO_MODELS;
    });
    loaded.then((m) => {
      if (alive && m.transcription.length > 0 && m.speech.length > 0) setModels(m);
    });
    return () => {
      alive = false;
    };
  }, []);
  return models;
}
