"use client";

import { useCallback, useEffect, useState } from "react";
import { useLanguage } from "@/lib/language-context";
import { translations } from "@/lib/translations";

type Entry = { id: string; title: string; body: string; source: "OWNER" | "SUPERVISOR" };
type Draft = { id: string | null; title: string; body: string };

const field =
  "w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100";
const quiet =
  "rounded px-1 text-xs font-medium text-zinc-500 dark:text-zinc-400 hover:text-zinc-900 dark:hover:text-zinc-100 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]";
const outline =
  "rounded-lg border border-zinc-200 dark:border-zinc-700 px-4 py-2 text-sm font-medium hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] disabled:opacity-50";

/**
 * Short facts the assistant knows on every channel. Saved on their own, like the documents above:
 * this sits inside the settings form, so no button here submits it.
 */
export default function AssistantNotes({ botId }: { botId: string }) {
  const { lang } = useLanguage();
  const t = translations[lang];
  const [entries, setEntries] = useState<Entry[] | null>(null);
  const [draft, setDraft] = useState<Draft | null>(null);
  const [busy, setBusy] = useState(false);
  const [failed, setFailed] = useState(false);
  const base = `/api/bots/${botId}/knowledge-entries`;

  const load = useCallback(() => {
    fetch(base)
      .then((r) => (r.ok ? r.json() : Promise.reject()))
      .then(setEntries)
      .catch(() => setFailed(true));
  }, [base]);

  useEffect(() => {
    load();
  }, [load]);

  async function call(url: string, method: string, body?: unknown) {
    setBusy(true);
    setFailed(false);
    const res = await fetch(url, {
      method,
      headers: { "Content-Type": "application/json" },
      body: body === undefined ? undefined : JSON.stringify(body),
    }).catch(() => null);
    setBusy(false);
    if (!res?.ok) {
      setFailed(true);
      return false;
    }
    load();
    return true;
  }

  async function save() {
    if (!draft) return;
    const ok = await call(draft.id ? `${base}/${draft.id}` : base, draft.id ? "PUT" : "POST", {
      title: draft.title,
      body: draft.body,
    });
    if (ok) setDraft(null);
  }

  const editor = draft && (
    <div className="space-y-2 rounded-lg border border-zinc-200 dark:border-zinc-700 p-3">
      <input
        aria-label={t.assistantNotesTitleField}
        placeholder={t.assistantNotesTitleField}
        maxLength={120}
        value={draft.title}
        onChange={(e) => setDraft({ ...draft, title: e.target.value })}
        onKeyDown={(e) => {
          if (e.key === "Enter") e.preventDefault();
        }}
        className={field}
      />
      <textarea
        aria-label={t.assistantNotesBodyField}
        placeholder={t.assistantNotesBodyField}
        rows={3}
        maxLength={2000}
        value={draft.body}
        onChange={(e) => setDraft({ ...draft, body: e.target.value })}
        className={field}
      />
      <div className="flex gap-2">
        <button
          type="button"
          onClick={save}
          disabled={busy || !draft.title.trim() || !draft.body.trim()}
          className={outline}
        >
          {t.saveChanges}
        </button>
        <button type="button" onClick={() => setDraft(null)} className={quiet}>
          {t.cancel}
        </button>
      </div>
    </div>
  );

  return (
    <div className="border-t border-zinc-100 dark:border-zinc-800 pt-5">
      <h3 className="font-semibold mb-1">{t.assistantNotesTitle}</h3>
      <p className="text-xs text-zinc-500 dark:text-zinc-400 mb-3">{t.assistantNotesIntro}</p>
      {failed && (
        <p role="alert" className="text-xs text-red-600 dark:text-red-400 mb-2">
          {t.assistantNotesError}
        </p>
      )}
      {entries?.length === 0 && !draft && (
        <p className="text-xs text-zinc-500 dark:text-zinc-400 mb-2">{t.assistantNotesEmpty}</p>
      )}
      <div className="space-y-1 mb-2">
        {entries?.map((entry) =>
          draft?.id === entry.id ? (
            <div key={entry.id}>{editor}</div>
          ) : (
            <div key={entry.id} className="flex items-start gap-3 bg-zinc-50 dark:bg-zinc-800/50 rounded-lg px-3 py-2">
              <div className="min-w-0 flex-1">
                <p className="text-sm font-medium break-words">{entry.title}</p>
                <p className="text-sm text-zinc-600 dark:text-zinc-300 whitespace-pre-wrap break-words">{entry.body}</p>
                {entry.source === "SUPERVISOR" && (
                  <p className="mt-1 text-xs text-zinc-500 dark:text-zinc-400">{t.assistantNotesProposed}</p>
                )}
              </div>
              <button
                type="button"
                onClick={() => setDraft({ id: entry.id, title: entry.title, body: entry.body })}
                className={quiet}
              >
                {t.assistantNotesEdit}
              </button>
              <button
                type="button"
                onClick={() => {
                  if (window.confirm(t.assistantNotesDeleteConfirm)) {
                    call(`${base}/${entry.id}`, "DELETE");
                  }
                }}
                className="text-red-500 text-xs hover:text-red-700 dark:hover:text-red-400 font-medium shrink-0"
              >
                {t.remove}
              </button>
            </div>
          ),
        )}
      </div>
      {draft && draft.id === null && editor}
      {!draft && (
        <button type="button" onClick={() => setDraft({ id: null, title: "", body: "" })} className={outline}>
          {t.assistantNotesAdd}
        </button>
      )}
    </div>
  );
}
