const API_ORIGIN = "http://localhost:8080";
const API_BASE = `${API_ORIGIN}/api`;

export async function api(path, { method = "GET", body } = {}) {
  const res = await fetch(`${API_BASE}${path}`, {
    method,
    credentials: "include",
    headers: body ? { "Content-Type": "application/json" } : undefined,
    body: body ? JSON.stringify(body) : undefined,
  });
  if (res.status === 204) return null;
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(data.message || `Request failed (${res.status})`);
  return data;
}

export async function uploadImage(designId, file) {
  const form = new FormData();
  form.append("file", file);
  const res = await fetch(`${API_BASE}/artist/designs/${designId}/image`, {
    method: "POST",
    credentials: "include",
    body: form, // browser sets the multipart Content-Type itself
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(data.message || `Upload failed (${res.status})`);
  return data;
}

export const imageSrc = (url) => (url ? `${API_ORIGIN}${url}` : null);

export const money = (n) =>
  Number(n).toLocaleString("en-PH", { style: "currency", currency: "PHP" });

export function todayLocal() {
  const d = new Date();
  const pad = (n) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

export const fmtDateTime = (iso) =>
  new Date(iso).toLocaleString(undefined, {
    weekday: "short",
    month: "short",
    day: "numeric",
    hour: "numeric",
    minute: "2-digit",
  });

export const fmtTime = (iso) =>
  new Date(iso).toLocaleTimeString(undefined, { hour: "numeric", minute: "2-digit" });