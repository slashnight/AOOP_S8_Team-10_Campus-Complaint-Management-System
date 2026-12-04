const API_BASE = import.meta.env.VITE_API_URL || import.meta.env.VITE_API_BASE_URL || '/api';

function getAuthSession() {
  try {
    const raw = localStorage.getItem('campusresolve_session');
    return raw ? JSON.parse(raw) : null;
  } catch {
    return null;
  }
}

export function setAuthSession(session) {
  localStorage.setItem('campusresolve_session', JSON.stringify(session));
}

function sleep(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

export async function apiRequest(path, options = {}) {
  const session = getAuthSession();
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
      // Vite proxy returns 500/502/503/504 with empty or non-JSON text when port 8080 is still booting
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
    throw new Error(message);
  }
  return data;
}
