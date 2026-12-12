import { NextResponse } from "next/server";

const BACKEND_URL = process.env.EXPRESSAI_BACKEND_URL || "";
const INTERNAL_TOKEN = process.env.EXPRESSAI_BACKEND_INTERNAL_TOKEN || "";

export function backendIsConfigured() {
  return BACKEND_URL.length > 0 && INTERNAL_TOKEN.length > 0;
}

export function backendUnavailable() {
  return NextResponse.json({ error: "Service unavailable" }, { status: 503 });
}

export function backendUrl(path: string) {
  return `${BACKEND_URL}${path}`;
}

export function backendHeaders(email?: string, extraHeaders?: HeadersInit) {
  const headers = new Headers(extraHeaders);
  headers.set("Content-Type", "application/json");
  headers.set("X-ExpressAi-Internal-Token", INTERNAL_TOKEN);
  if (email) {
    headers.set("X-ExpressAi-User-Email", email);
  }
  return headers;
}

export async function backendFetch(
  path: string,
  options?: RequestInit,
  email?: string,
) {
  if (!backendIsConfigured()) {
    throw new Error("Backend proxy is not configured");
  }

  return fetch(backendUrl(path), {
    ...options,
    headers: backendHeaders(email, options?.headers),
  });
}
