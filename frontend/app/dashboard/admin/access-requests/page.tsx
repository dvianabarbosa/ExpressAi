"use client";

import { FormEvent, ReactNode, useCallback, useEffect, useState } from "react";

// Operator tool (English only): who asked for access, and who may create an account.

interface Person {
  email: string;
  name: string | null;
  message: string | null;
  date: string;
  status: "waiting" | "approved" | "joined";
  requested: boolean;
}

interface Inventory {
  people: Person[];
  truncated: boolean;
}

const field =
  "mt-1 w-full min-h-[40px] rounded-lg border border-zinc-200 dark:border-zinc-700 bg-white dark:bg-zinc-900 px-3 py-2 text-sm text-zinc-900 dark:text-zinc-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]";
const primaryBtn =
  "inline-flex items-center justify-center min-h-[40px] bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 dark:focus-visible:ring-offset-zinc-900 disabled:opacity-50";
const secondaryBtn =
  "inline-flex items-center justify-center min-h-[40px] border border-zinc-200 dark:border-zinc-700 text-zinc-700 dark:text-zinc-200 text-sm font-medium px-4 py-2 rounded-lg hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] disabled:opacity-50";
const dangerBtn =
  "inline-flex items-center justify-center min-h-[40px] bg-red-600 text-white text-sm font-medium px-4 py-2 rounded-lg hover:bg-red-700 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-red-500 disabled:opacity-50";
const card =
  "rounded-2xl border border-zinc-100 dark:border-zinc-800 bg-white dark:bg-zinc-900 p-6";
const muted = "text-sm text-zinc-500 dark:text-zinc-400";
const row =
  "flex flex-wrap items-start justify-between gap-3 border-t border-zinc-100 dark:border-zinc-800 pt-4 first:border-t-0 first:pt-0";

const day = (iso: string) => new Date(iso).toLocaleDateString();

export default function AccessRequestsPage() {
  const [data, setData] = useState<Inventory | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [done, setDone] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [origin, setOrigin] = useState("");
  /** The change waiting for a second click: `approve:<email>` or `remove:<email>`. */
  const [asking, setAsking] = useState<string | null>(null);

  const load = useCallback(async () => {
    try {
      const res = await fetch("/api/admin/access-requests");
      if (res.status === 403) throw new Error("This page is for the platform operator only.");
      if (!res.ok) throw new Error(`Could not load the requests (HTTP ${res.status}).`);
      setData(await res.json());
      setLoadError(null);
    } catch (e) {
      setLoadError(e instanceof Error ? e.message : "Could not load the requests.");
    }
  }, []);

  useEffect(() => {
    setOrigin(window.location.origin);
    load();
  }, [load]);

  async function change(method: "POST" | "DELETE", body: Record<string, unknown>, success: string) {
    if (busy) return false;
    setBusy(true);
    setError(null);
    setDone(null);
    try {
      const res = await fetch("/api/admin/allowed-emails", {
        method,
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(body),
      });
      if (!res.ok) {
        setError(
          res.status === 403
            ? "This page is for the platform operator only."
            : `That did not work (HTTP ${res.status}). Check the email and try again.`,
        );
        return false;
      }
      setDone(success);
      return true;
    } catch {
      setError("No answer from the server. Reload the page to see whether it was done.");
      return false;
    } finally {
      setBusy(false);
      setAsking(null);
      load();
    }
  }

  async function add(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = e.currentTarget;
    const email = String(new FormData(form).get("email") ?? "").trim();
    if (await change("POST", { email }, `Access given to ${email}.`)) form.reset();
  }

  async function copy(text: string) {
    setError(null);
    try {
      await navigator.clipboard.writeText(text);
      setDone("Address copied.");
    } catch {
      setDone(null);
      setError("Could not copy. Select the address and copy it by hand.");
    }
  }

  function confirmable(
    key: string,
    email: string,
    label: string,
    question: string,
    yes: string,
    yesBtn: string,
    run: () => void,
  ): ReactNode {
    if (asking !== key) {
      return (
        <button
          type="button"
          className={secondaryBtn}
          aria-label={`${label}: ${email}`}
          disabled={busy}
          onClick={() => setAsking(key)}
        >
          {label}
        </button>
      );
    }
    return (
      <div className="flex flex-wrap items-center gap-2 text-sm">
        <span className="break-all">{question}</span>
        <button type="button" className={yesBtn} aria-label={`${yes}: ${email}`} disabled={busy} onClick={run}>
          {yes}
        </button>
        <button type="button" className={secondaryBtn} aria-label={`Cancel: ${email}`} onClick={() => setAsking(null)}>
          Cancel
        </button>
      </div>
    );
  }

  if (!data) {
    return loadError ? (
      <p className="text-sm text-red-600 dark:text-red-400" role="alert">{loadError}</p>
    ) : (
      <p className="text-sm text-zinc-500 dark:text-zinc-400" role="status">Loading…</p>
    );
  }

  const waiting = data.people.filter((p) => p.status === "waiting");
  const approved = data.people.filter((p) => p.status === "approved");
  const joined = data.people.filter((p) => p.status === "joined");
  const signupUrl = `${origin}/auth/signup`;

  return (
    <div className="max-w-3xl space-y-6">
      <div>
        <h1 className="text-xl md:text-2xl font-bold">Access requests</h1>
        <p className={`mt-1 ${muted}`}>
          People need your approval before they can create an account. Approving does not send them an
          email, so you must tell them yourself.
        </p>
      </div>

      <div className={`${card} flex flex-wrap items-center justify-between gap-3`}>
        <div className="min-w-0">
          <p className="text-sm font-semibold text-zinc-700 dark:text-zinc-200">Sign-up address</p>
          <p className="mt-1 break-all font-mono text-sm">{signupUrl}</p>
        </div>
        <button type="button" className={secondaryBtn} onClick={() => copy(signupUrl)}>
          Copy
        </button>
      </div>

      {(error || loadError) && (
        <p className="text-sm text-red-600 dark:text-red-400" role="alert">{error ?? loadError}</p>
      )}
      {done && <p className="text-sm text-green-700 dark:text-green-300" role="status">{done}</p>}
      {data.truncated && (
        <p className={muted}>Only the newest 500 requests and 500 approvals are shown. Older ones are missing.</p>
      )}

      <section className={card}>
        <h2 className="text-sm font-semibold text-zinc-700 dark:text-zinc-200">Waiting ({waiting.length})</h2>
        {waiting.length === 0 ? (
          <p className={`mt-2 ${muted}`}>Nobody is waiting.</p>
        ) : (
          <ul className="mt-3 space-y-4">
            {waiting.map((p) => (
              <li key={p.email} className={row}>
                <div className="min-w-0 flex-1 text-sm">
                  <p className="font-medium break-words">{p.name}</p>
                  <p className="break-all">{p.email}</p>
                  <p className={muted}>{day(p.date)}</p>
                  {p.message && <p className="mt-2 whitespace-pre-wrap break-words">{p.message}</p>}
                </div>
                {confirmable(
                  `approve:${p.email}`,
                  p.email,
                  "Approve",
                  `Approve ${p.email}?`,
                  "Yes, approve",
                  primaryBtn,
                  () => change("POST", { email: p.email, note: p.name }, `${p.email} approved. Tell them they can sign up.`),
                )}
              </li>
            ))}
          </ul>
        )}
      </section>

      <section className={card}>
        <h2 className="text-sm font-semibold text-zinc-700 dark:text-zinc-200">
          Approved, no account yet ({approved.length})
        </h2>
        {approved.length === 0 ? (
          <p className={`mt-2 ${muted}`}>Everyone approved has an account.</p>
        ) : (
          <ul className="mt-3 space-y-4">
            {approved.map((p) => (
              <li key={p.email} className={row}>
                <div className="min-w-0 flex-1 text-sm">
                  <p className="break-all">{p.email}</p>
                  <p className={muted}>{day(p.date)}</p>
                </div>
                {confirmable(
                  `remove:${p.email}`,
                  p.email,
                  "Remove access",
                  `Remove access for ${p.email}?`,
                  "Yes, remove",
                  dangerBtn,
                  () => change("DELETE", { email: p.email }, `Access removed for ${p.email}.`),
                )}
              </li>
            ))}
          </ul>
        )}
      </section>

      <section className={card}>
        <h2 className="text-sm font-semibold text-zinc-700 dark:text-zinc-200">Has an account ({joined.length})</h2>
        <details className="mt-2 text-sm">
          <summary className="cursor-pointer">Show emails</summary>
          <ul className="mt-2 space-y-1">
            {joined.map((p) => (
              <li key={p.email} className="break-all">{p.email}</li>
            ))}
          </ul>
        </details>
      </section>

      <form className={`${card} space-y-4`} onSubmit={add}>
        <h2 className="text-sm font-semibold text-zinc-700 dark:text-zinc-200">Add someone directly</h2>
        <label className="block text-sm">
          Email
          <input name="email" type="email" required autoComplete="off" className={field} />
        </label>
        <button type="submit" className={primaryBtn} disabled={busy}>
          Give access
        </button>
      </form>
    </div>
  );
}
