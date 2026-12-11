import { ApiError } from './errors.js';

// Xiaomi MiMo speech-synthesis v2.5 (OpenAI-compatible chat/completions with audio).
// The API key lives only in the gateway environment (backend/.env), never in the APK.
const ENDPOINT = 'https://api.xiaomimimo.com/v1/chat/completions';

export async function synthesizeSpeech(text, { apiKey, timeoutMs = 8000, voice = 'Chloe' } = {}) {
  if (!apiKey) throw new ApiError(503, 'TTS_UNCONFIGURED', 'MIMO_API_KEY is not configured');
  const t = String(text ?? '').trim();
  if (!t) throw new ApiError(400, 'TTS_EMPTY', 'text is required');
  if (t.length > 500) throw new ApiError(413, 'TTS_TOO_LONG', 'text exceeds 500 characters');
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const res = await fetch(ENDPOINT, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${apiKey}` },
      body: JSON.stringify({
        model: 'mimo-v2.5-tts',
        messages: [{ role: 'user', content: t }],
        audio: { format: 'wav', voice },
      }),
      signal: controller.signal,
    });
    if (!res.ok) throw new ApiError(502, 'TTS_UPSTREAM', `MiMo TTS upstream status ${res.status}`);
    const data = await res.json();
    const b64 = data?.choices?.[0]?.message?.audio?.data;
    if (!b64) throw new ApiError(502, 'TTS_NO_AUDIO', 'MiMo TTS returned no audio');
    return Buffer.from(b64, 'base64');
  } catch (error) {
    if (error instanceof ApiError) throw error;
    throw new ApiError(502, 'TTS_UPSTREAM', 'MiMo TTS request failed');
  } finally {
    clearTimeout(timer);
  }
}