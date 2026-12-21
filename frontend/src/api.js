// Thin fetch wrappers. They resolve to { status, data } for any HTTP response and only reject on
// network errors or an aborted signal. The Tax ID is only ever sent in a POST body.

async function readJson(response) {
  try {
    return await response.json();
  } catch {
    return null;
  }
}

export async function submitApplication(body, idempotencyKey, signal) {
  const response = await fetch('/api/applications', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'Idempotency-Key': idempotencyKey },
    body: JSON.stringify(body),
    signal,
  });
  return { status: response.status, data: await readJson(response) };
}

export async function getByKey(idempotencyKey, signal) {
  const response = await fetch(`/api/applications/by-key/${encodeURIComponent(idempotencyKey)}`, {
    signal,
  });
  return { status: response.status, data: await readJson(response) };
}

// Only ids and the status filter go in URLs, never the Tax ID.
export async function listApplications(status, signal) {
  const query = status ? `?status=${encodeURIComponent(status)}` : '';
  const response = await fetch(`/api/applications${query}`, { signal });
  return { status: response.status, data: await readJson(response) };
}

export async function getApplication(id, signal) {
  const response = await fetch(`/api/applications/${encodeURIComponent(id)}`, { signal });
  return { status: response.status, data: await readJson(response) };
}

export async function retryApplication(id, signal) {
  const response = await fetch(`/api/applications/${encodeURIComponent(id)}/retry`, {
    method: 'POST',
    signal,
  });
  return { status: response.status, data: await readJson(response) };
}

export async function getBureauStats(signal) {
  const response = await fetch('/mock-bureau/stats', { signal });
  return { status: response.status, data: await readJson(response) };
}
