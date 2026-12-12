"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { useLanguage } from "@/lib/language-context";
import { translations } from "@/lib/translations";

interface Contact {
  phone: string;
  name: string | null;
  source: "MANUAL" | "PHONE";
  muted: boolean;
  updatedAt: string;
}

interface Directory {
  contacts: Contact[];
  phoneContactsSync: boolean;
  phoneContactsSyncedAt: string | null;
  coexistence: boolean;
}

const E164_REGEX = /^\+[1-9]\d{1,14}$/;

/** Settings → General → Contacts (spec 2026-09-09-muted-contacts §8). Every action saves
 *  immediately — this card is not part of the General tab's Save button, like knowledge
 *  documents. Muting pauses the number's thread now; unmuting resumes it. */
export default function ContactsCard({ botId, coexistence }: { botId: string; coexistence: boolean }) {
  const { lang } = useLanguage();
  const t = translations[lang];
  const [dir, setDir] = useState<Directory | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [phone, setPhone] = useState("");
  const [name, setName] = useState("");
  const [phoneError, setPhoneError] = useState("");
  const [query, setQuery] = useState("");
  const [syncNotice, setSyncNotice] = useState<string | null>(null);

  const load = useCallback(() => {
    fetch(`/api/bots/${botId}/contacts`)
      .then((r) => (r.ok ? r.json() : Promise.reject()))
      .then((d: Directory) => { setDir(d); setError(null); })
      .catch(() => setError(t.contactsError));
  }, [botId, t.contactsError]);

  useEffect(() => { load(); }, [load]);

  async function run(action: () => Promise<Response>) {
    if (busy) return null;
    setBusy(true);
    setError(null);
    try {
      const res = await action();
      if (!res.ok) {
        let message = t.contactsError;
        try { const data = await res.json(); message = data?.error || data?.message || message; } catch { /* keep generic */ }
        setError(message);
        return null;
      }
      return res;
    } catch {
      setError(t.contactsError);
      return null;
    } finally {
      setBusy(false);
    }
  }

  async function add() {
    const trimmed = phone.replace(/\s+/g, "");
    if (!E164_REGEX.test(trimmed)) { setPhoneError(t.numberFormatError); return; }
    setPhoneError("");
    const res = await run(() => fetch(`/api/bots/${botId}/contacts`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ phone: trimmed, name: name.trim() || null }),
    }));
    if (res) { setPhone(""); setName(""); load(); }
  }

  async function setMuted(c: Contact, muted: boolean) {
    const res = await run(() => fetch(`/api/bots/${botId}/contacts/${encodeURIComponent(c.phone)}`, {
      method: "PATCH",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ muted }),
    }));
    if (res) load();
  }

  async function remove(c: Contact) {
    if (!window.confirm(t.contactsDeleteConfirm)) return;
    const res = await run(() => fetch(`/api/bots/${botId}/contacts/${encodeURIComponent(c.phone)}`, { method: "DELETE" }));
    if (res) load();
  }

  async function togglePhoneSync(enabled: boolean) {
    setSyncNotice(null);
    const res = await run(() => fetch(`/api/bots/${botId}/contacts/phone-sync`, {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ enabled }),
    }));
    if (!res) return;
    const result = await res.json();
    if (result.enabled && !result.syncRequested) setSyncNotice(t.contactsSyncCouldNotPull);
    load();
  }

  const visible = useMemo(() => {
    const list = dir?.contacts ?? [];
    const q = query.trim().toLowerCase();
    if (!q) return list;
    return list.filter((c) => c.phone.includes(q) || (c.name ?? "").toLowerCase().includes(q));
  }, [dir, query]);

  const mutedCount = (dir?.contacts ?? []).filter((c) => c.muted).length;
  const inputCls = "border border-zinc-200 dark:border-zinc-700 rounded-lg px-4 py-2 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500";

  return (
    <div>
      <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{t.contactsTitle}</label>
      <p className="text-xs text-zinc-500 dark:text-zinc-400 mb-3">{t.contactsExplainer}</p>

      <div className="flex flex-col sm:flex-row gap-2 mb-2">
        <input
          type="text"
          placeholder="+34 600 111 222"
          value={phone}
          onChange={(e) => { setPhone(e.target.value); setPhoneError(""); }}
          onKeyDown={(e) => { if (e.key === "Enter") { e.preventDefault(); add(); } }}
          className={`flex-1 ${inputCls}`}
          aria-label={t.contactsTitle}
        />
        <input
          type="text"
          placeholder={t.contactsNamePlaceholder}
          value={name}
          onChange={(e) => setName(e.target.value)}
          onKeyDown={(e) => { if (e.key === "Enter") { e.preventDefault(); add(); } }}
          className={`flex-1 ${inputCls}`}
        />
        <button
          type="button"
          onClick={add}
          disabled={busy}
          className="bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors disabled:opacity-50"
        >
          {t.contactsMute}
        </button>
      </div>
      {phoneError && <p className="text-xs text-red-600 dark:text-red-400 mb-2">{phoneError}</p>}
      {error && <p className="text-xs text-red-600 dark:text-red-400 mb-2" role="alert">{error}</p>}

      {coexistence && dir && (
        <div className="mb-3 rounded-lg border border-zinc-200 dark:border-zinc-700 p-3">
          <label className="flex items-center gap-2 cursor-pointer">
            <input
              type="checkbox"
              checked={dir.phoneContactsSync}
              onChange={(e) => togglePhoneSync(e.target.checked)}
              disabled={busy}
              className="accent-[#25D366]"
            />
            <span className="text-sm text-zinc-700 dark:text-zinc-200">{t.contactsPhoneSync}</span>
          </label>
          <p className="mt-1 text-xs text-zinc-500 dark:text-zinc-400">{t.contactsPhoneSyncHint}</p>
          <p className="mt-1 text-xs text-zinc-500 dark:text-zinc-400">
            {t.contactsLastSync}: {dir.phoneContactsSyncedAt ? new Date(dir.phoneContactsSyncedAt).toLocaleString() : t.contactsNeverSynced}
            {" · "}{mutedCount} {t.contactsMutedCount}
          </p>
          {syncNotice && <p className="mt-1 text-xs text-amber-600 dark:text-amber-400" role="status">{syncNotice}</p>}
        </div>
      )}

      {dir && dir.contacts.length > 20 && (
        <input
          type="search"
          placeholder={t.contactsSearch}
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          className={`w-full mb-2 ${inputCls}`}
        />
      )}

      {dir && dir.contacts.length === 0 && (
        <p className="text-xs text-zinc-500 dark:text-zinc-400">{t.contactsEmpty}</p>
      )}

      <div className="space-y-1">
        {visible.map((c) => (
          <div key={c.phone} className="flex items-center justify-between gap-3 bg-zinc-50 dark:bg-zinc-800/50 rounded-lg px-3 py-2">
            <div className="min-w-0">
              <div className="text-sm text-zinc-700 dark:text-zinc-200 truncate">
                {c.name ?? <span className="font-mono">{c.phone}</span>}
                <span className="ml-2 text-xs text-zinc-400 dark:text-zinc-500">
                  {c.source === "PHONE" ? t.contactsSourcePhone : t.contactsSourceManual}
                </span>
              </div>
              {c.name && <div className="text-xs font-mono text-zinc-500 dark:text-zinc-400">{c.phone}</div>}
            </div>
            <div className="flex items-center gap-3 shrink-0">
              <label className="flex items-center gap-1.5 cursor-pointer text-xs text-zinc-600 dark:text-zinc-300">
                <input
                  type="checkbox"
                  checked={c.muted}
                  onChange={(e) => setMuted(c, e.target.checked)}
                  disabled={busy}
                  className="accent-[#25D366]"
                />
                {c.muted ? t.contactsMuted : t.contactsUnmuted}
              </label>
              <button
                type="button"
                onClick={() => remove(c)}
                disabled={busy}
                className="text-red-500 text-xs hover:text-red-700 dark:hover:text-red-400 font-medium disabled:opacity-50"
              >
                {t.remove}
              </button>
            </div>
          </div>
        ))}
      </div>
    </div>
  );
}
