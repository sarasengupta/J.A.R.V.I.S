import { Capacitor, registerPlugin } from '@capacitor/core';
import { SpeechRecognition as NativeSpeechRecognition } from '@capacitor-community/speech-recognition';

const DeviceControl = registerPlugin('DeviceControl');

const BACKEND_URL_KEY = 'jarvis_backend_url';
const DEFAULT_BACKEND_URL = process.env.REACT_APP_BACKEND_URL || 'http://localhost:3001';

export function isNativeMobile() {
  return Capacitor.isNativePlatform();
}

export function getBackendBaseUrl() {
  try {
    const saved = localStorage.getItem(BACKEND_URL_KEY);
    if (saved && saved.trim()) {
      return saved.trim().replace(/\/+$/, '');
    }
  } catch (e) {}
  return DEFAULT_BACKEND_URL.replace(/\/+$/, '');
}

export function setBackendBaseUrl(url) {
  const cleaned = (url || '').trim().replace(/\/+$/, '');
  try {
    if (cleaned) {
      localStorage.setItem(BACKEND_URL_KEY, cleaned);
    } else {
      localStorage.removeItem(BACKEND_URL_KEY);
    }
  } catch (e) {}
  return getBackendBaseUrl();
}

function parseHourMinute(query = '') {
  const match = String(query).match(/(\d{1,2})(?::(\d{2}))?\s*(am|pm)?/i);
  if (!match) return { hour: 8, minute: 0 };
  let hour = parseInt(match[1], 10);
  const minute = match[2] ? parseInt(match[2], 10) : 0;
  const ampm = match[3] ? match[3].toLowerCase() : '';
  if (ampm === 'pm' && hour < 12) hour += 12;
  if (ampm === 'am' && hour === 12) hour = 0;
  return { hour: Math.max(0, Math.min(23, hour)), minute: Math.max(0, Math.min(59, minute)) };
}

/**
 * Execute an action on the Android device via Capacitor DeviceControl plugin,
 * or forward to the configured PC backend if targetDevice === 'pc' or PC-only.
 */
export async function executeMobileAction(actionData) {
  const { action, params = {} } = actionData || {};
  const backendUrl = getBackendBaseUrl();
  const hasRemotePc = backendUrl && !backendUrl.includes('localhost') && !backendUrl.includes('127.0.0.1');

  const forwardToPc = async () => {
    if (!hasRemotePc) {
      return {
        success: false,
        message: 'PC Backend URL is not configured. Tap "PC Link" to set your PC LAN address.'
      };
    }
    const res = await fetch(`${backendUrl}/api/action/execute`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(actionData)
    });
    return await res.json();
  };

  if (params.targetDevice === 'pc' || params.onPc) {
    return forwardToPc();
  }

  try {
    switch (action) {
      case 'open_app': {
        const target = params.app || params.appName || params.target || '';
        return await DeviceControl.openApp({ app: target });
      }
      case 'open_url':
      case 'launch_browser': {
        const url = params.url || params.query || 'https://www.google.com';
        return await DeviceControl.openUrl({ url });
      }
      case 'dial':
      case 'make_call':
      case 'call': {
        return await DeviceControl.dial({ number: params.number || params.phone || '' });
      }
      case 'open_settings': {
        return await DeviceControl.openSettings({ section: params.section || '' });
      }
      case 'manage_alarms': {
        const { hour, minute } = parseHourMinute(params.query || params.time || '');
        return await DeviceControl.setAlarm({
          hour,
          minute,
          label: params.label || params.query || 'J.A.R.V.I.S. Alarm'
        });
      }
      case 'system_control': {
        const cmd = String(params.cmd || params.command || '').toLowerCase();
        if (cmd.includes('flashlight') || cmd.includes('torch')) {
          const on = !cmd.includes('off');
          return await DeviceControl.toggleFlashlight({ on });
        }
        if (cmd.includes('wifi') || cmd.includes('bluetooth') || cmd.includes('settings') || cmd.includes('battery') || cmd.includes('display')) {
          return await DeviceControl.openSettings({ section: cmd });
        }
        if (cmd.includes('volume') || cmd.includes('mute')) {
          return await DeviceControl.setVolume({ direction: cmd });
        }
        return hasRemotePc
          ? await forwardToPc()
          : { success: false, message: `Mobile system command "${cmd}" is not supported natively.` };
      }
      case 'media_control': {
        const cmd = String(params.cmd || params.action || params.command || '').toLowerCase();
        if (cmd.includes('volume') || cmd.includes('mute')) {
          return await DeviceControl.setVolume({ direction: cmd });
        }
        return hasRemotePc
          ? await forwardToPc()
          : { success: false, message: 'Connect to PC Link for desktop media control.' };
      }
      default:
        return await forwardToPc();
    }
  } catch (err) {
    console.warn('[Mobile Action Error]', err);
    return { success: false, error: err.message, message: err.message };
  }
}

let nativeLoopActive = false;
let partialListenerHandle = null;
let stateListenerHandle = null;

export async function startNativeSpeechLoop({ onStart, onPartial, onFinal, onError }) {
  if (!isNativeMobile()) return false;
  nativeLoopActive = true;

  try {
    const avail = await NativeSpeechRecognition.available();
    if (!avail?.available) {
      onError?.('Speech recognition service is not available on this Android device.');
      return false;
    }

    const perm = await NativeSpeechRecognition.checkPermissions();
    if (perm?.speechRecognition !== 'granted') {
      const req = await NativeSpeechRecognition.requestPermissions();
      if (req?.speechRecognition !== 'granted') {
        onError?.('Microphone permission denied. Please allow Microphone in Android App Settings.');
        return false;
      }
    }

    if (partialListenerHandle) {
      await partialListenerHandle.remove();
      partialListenerHandle = null;
    }
    if (stateListenerHandle) {
      await stateListenerHandle.remove();
      stateListenerHandle = null;
    }

    let lastPartial = '';

    partialListenerHandle = await NativeSpeechRecognition.addListener('partialResults', (data) => {
      const text = data?.matches?.[0] || '';
      if (text) {
        lastPartial = text;
        onPartial?.(text);
      }
    });

    const listenOnce = async () => {
      if (!nativeLoopActive) return;
      lastPartial = '';
      try {
        onStart?.();
        const result = await NativeSpeechRecognition.start({
          language: 'en-US',
          maxResults: 3,
          prompt: 'Listening...',
          partialResults: true,
          popup: false
        });
        const finalMatch = result?.matches?.[0] || lastPartial;
        if (finalMatch && finalMatch.trim()) {
          onFinal?.(finalMatch.trim());
        }
      } catch (err) {
        // Android SpeechRecognizer throws on silence/no-match; restart loop quietly
        const msg = String(err?.message || err || '');
        if (msg.toLowerCase().includes('permission')) {
          onError?.('Microphone permission required for voice commands.');
          nativeLoopActive = false;
          return;
        }
      }
      if (nativeLoopActive) {
        setTimeout(listenOnce, 350);
      }
    };

    listenOnce();
    return true;
  } catch (err) {
    onError?.(err?.message || 'Failed to start native Android speech recognition.');
    return false;
  }
}

export async function stopNativeSpeechLoop() {
  nativeLoopActive = false;
  try {
    await NativeSpeechRecognition.stop();
  } catch (e) {}
  try {
    if (partialListenerHandle) {
      await partialListenerHandle.remove();
      partialListenerHandle = null;
    }
    if (stateListenerHandle) {
      await stateListenerHandle.remove();
      stateListenerHandle = null;
    }
  } catch (e) {}
}
