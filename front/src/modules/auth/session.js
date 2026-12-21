import { request } from '../../api/http.js';

const key = 'repair.admin.session';

export function readSession() {
  try {
    const session = JSON.parse(sessionStorage.getItem(key));
    if (session?.accessToken && session.expiresAt > Date.now()) return session;
    sessionStorage.removeItem(key);
  } catch {
    // A blocked browser storage operation does not prevent login for this page.
  }
  return null;
}

export function saveSession(session) {
  try {
    if (session) sessionStorage.setItem(key, JSON.stringify(session));
    else sessionStorage.removeItem(key);
  } catch {
    // The active page can still use its in-memory session.
  }
}

export async function login(body) {
  const result = await request('/auth/login', { method: 'POST', body });
  return { ...result, phone: body.phone, expiresAt: Date.now() + result.expiresIn * 1000 };
}
