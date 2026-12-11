import test from 'node:test';
import assert from 'node:assert/strict';
import { synthesizeSpeech } from '../src/tts.js';

test('tts rejects missing key', async () => {
  await assert.rejects(() => synthesizeSpeech('你好', { apiKey: '' }), /MIMO_API_KEY/);
});

test('tts rejects empty text', async () => {
  await assert.rejects(() => synthesizeSpeech('   ', { apiKey: 'k' }), /text is required/);
});

test('tts rejects overlong text', async () => {
  await assert.rejects(() => synthesizeSpeech('x'.repeat(501), { apiKey: 'k' }), /500/);
});