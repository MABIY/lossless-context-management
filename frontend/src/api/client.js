const BASE = '/api';

async function request(url, options = {}) {
  const res = await fetch(`${BASE}${url}`, {
    headers: { 'Content-Type': 'application/json', ...options.headers },
    ...options,
  });
  if (!res.ok && res.status !== 204) {
    throw new Error(`Request failed: ${res.status} ${res.statusText}`);
  }
  if (res.status === 204) return null;
  return res.json();
}

export const createSession = () =>
  request('/sessions', { method: 'POST' });

export const getSessions = () =>
  request('/sessions');

export const deleteSession = (id) =>
  request(`/sessions/${id}`, { method: 'DELETE' });

export const chat = (sessionId, message) =>
  request('/chat', {
    method: 'POST',
    body: JSON.stringify({ sessionId, message }),
  });

export const getContext = (sessionId) =>
  request(`/context/${sessionId}`);

export const triggerCompress = (sessionId) =>
  request(`/context/${sessionId}/compress`, { method: 'POST' });

export const getDemoStrategies = () =>
  request('/demo/strategies');

export const getDemoContext = (strategyName) =>
  request(`/demo/${strategyName}`);
