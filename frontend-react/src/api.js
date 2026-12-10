const API_BASE = import.meta.env.VITE_API_URL || import.meta.env.VITE_API_BASE_URL || '/api';

function getSessionKeyForRole(role) {
  return role ? `campusresolve_session_${role}` : 'campusresolve_session';
}

function getAuthSession(role) {
  try {
    const key = getSessionKeyForRole(role);
    const raw = localStorage.getItem(key);
    return raw ? JSON.parse(raw) : null;
  } catch {
    return null;
  }
}

export function setAuthSession(session) {
  const role = session?.user?.role;
  const key = getSessionKeyForRole(role);
  localStorage.setItem(key, JSON.stringify(session));
}

export async function encryptSensitivePayload(payloadObj) {
  if (typeof window !== 'undefined' && window.crypto && window.crypto.subtle) {
    const keyRes = await apiRequest('/auth/public-key', { method: 'GET' });
    if (keyRes && keyRes.publicKey) {
      const binaryDer = Uint8Array.from(atob(keyRes.publicKey), (c) => c.charCodeAt(0));
      const rsaKey = await window.crypto.subtle.importKey(
        'spki',
        binaryDer.buffer,
        { name: 'RSA-OAEP', hash: 'SHA-256' },
        false,
        ['encrypt']
      );
      const plaintextBytes = new TextEncoder().encode(
        JSON.stringify({ ...payloadObj, ts: Date.now() })
      );
      const cipherBuffer = await window.crypto.subtle.encrypt({ name: 'RSA-OAEP' }, rsaKey, plaintextBytes);
      const cipherBytes = new Uint8Array(cipherBuffer);
      let binary = '';
      for (let i = 0; i < cipherBytes.length; i++) {
        binary += String.fromCharCode(cipherBytes[i]);
      }
      return { encryptedPayload: btoa(binary) };
    }
  }
  return payloadObj;
}

function sleep(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

export async function apiRequest(path, options = {}) {
  const session = getAuthSession(options.role);
  const headers = {
    'Content-Type': 'application/json',
    ...(options.headers || {}),
  };
  if (session?.accessToken) {
    headers.Authorization = `Bearer ${session.accessToken}`;
  }

  let res = null;
  let lastErr = null;
  for (let attempt = 0; attempt < 3; attempt++) {
    try {
      res = await fetch(`${API_BASE}${path}`, {
        ...options,
        headers,
      });
      if (res.status >= 502 && res.status <= 504 && attempt < 2) {
        await sleep(1200 * (attempt + 1));
        continue;
      }
      break;
    } catch (err) {
      lastErr = err;
      if (attempt < 2) {
        await sleep(1200 * (attempt + 1));
      }
    }
  }

  if (!res) {
    throw new Error(
      lastErr?.message === 'Failed to fetch'
        ? 'Cannot reach Java Backend on port 8080. Run "npm run dev" from the project root or ".\\start-local.ps1".'
        : (lastErr?.message || 'Network connection error.')
    );
  }

  const text = await res.text();
  let data = null;
  try {
    data = text ? JSON.parse(text) : null;
  } catch {
    data = text;
  }

  if (!res.ok) {
    if (res.status >= 500 && (!data || typeof data === 'string')) {
      throw new Error('Java Backend on port 8080 is starting up or offline. Please wait a few seconds or run "npm run dev" from the project root.');
    }
    const message = data?.error || data?.message || `Request failed (${res.status})`;
    const apiErr = new Error(message);
    if (data && typeof data === 'object') {
      apiErr.errorCode = data.errorCode || null;
      apiErr.details = data.details || null;
    }
    throw apiErr;
  }
  return data;
}
