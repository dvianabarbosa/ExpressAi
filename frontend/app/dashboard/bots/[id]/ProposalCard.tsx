"use client";

import { useState } from "react";
import { useLanguage } from "@/lib/language-context";
import { translations } from "@/lib/translations";

export type Proposal = {
  id: string;
  kind:
    | "SEND_EMAIL"
    | "REPLY_EMAIL"
    | "UPDATE_CALENDAR_EVENT"
    | "CANCEL_CALENDAR_EVENT"
    | "CONFIGURE_AUTOMATION"
    | "ADD_KNOWLEDGE_ENTRY"
    | "EDIT_INSTRUCTIONS"
    | "RESTORE_INSTRUCTIONS"
    | "CHANGE_SETTINGS";
  summary: string;
  status: "PENDING" | "EXECUTING" | "EXECUTED" | "CANCELLED" | "FAILED" | "EXPIRED";
  payload: Record<string, unknown>;
  createdAt: string;
};

type Change = { field?: string; before: string; after: string; context?: string };

/** The passages a proposal changes, or none when the payload is not the expected shape: the card
 *  then falls back to the summary, which always says what will happen. */
function changesOf(proposal: Proposal): Change[] {
  const raw = proposal.payload.changes;
  if (!Array.isArray(raw)) return [];
  return raw.map((c) => ({
    field: typeof c?.field === "string" ? c.field : undefined,
    before: String(c?.before ?? ""),
    after: String(c?.after ?? ""),
    context: typeof c?.context === "string" ? c.context : undefined,
  }));
}

/** Something the assistant may not do on its own. Nothing runs until Approve. */
export default function ProposalCard({
  botId,
  proposal,
  onDecided,
  onTry,
}: {
  botId: string;
  proposal: Proposal;
  onDecided: () => void;
  /** Opens the test chat on the proposed text. */
  onTry: () => void;
}) {
  const { lang } = useLanguage();
  const t = translations[lang];
  const isText = proposal.kind === "EDIT_INSTRUCTIONS" || proposal.kind === "RESTORE_INSTRUCTIONS";
  const isSettings = proposal.kind === "CHANGE_SETTINGS";
  const changes = isText || isSettings ? changesOf(proposal) : [];
  const fieldNames: Record<string, string> = {
    name: t.proposalFieldName,
    language: t.proposalFieldLanguage,
    timezone: t.proposalFieldTimezone,
    website: t.proposalFieldWebsite,
    description: t.proposalFieldDescription,
    street: t.proposalFieldStreet,
    city: t.proposalFieldCity,
    postalCode: t.proposalFieldPostal,
    phone: t.proposalFieldPhone,
    instagram: t.proposalFieldInstagram,
    mapsUrl: t.proposalFieldMaps,
  };
  const isNote = proposal.kind === "ADD_KNOWLEDGE_ENTRY";
  const [text, setText] = useState(String(proposal.payload.body ?? ""));
  const [busy, setBusy] = useState(false);
  const [failed, setFailed] = useState(false);
  const pending = proposal.status === "PENDING";

  async function decide(action: "approve" | "decline") {
    setBusy(true);
    setFailed(false);
    const res = await fetch(`/api/bots/${botId}/proposals/${proposal.id}/${action}`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(action === "approve" && isNote ? { text } : {}),
    }).catch(() => null);
    // 409 means it was already decided elsewhere; the refresh shows how.
    if (!res || (!res.ok && res.status !== 409)) setFailed(true);
    await onDecided();
    setBusy(false);
  }

  const state: Record<Proposal["status"], string> = {
    PENDING: t.proposalPending,
    EXECUTING: t.proposalExecuting,
    EXECUTED: t.proposalDone,
    CANCELLED: t.proposalDeclined,
    FAILED: t.proposalFailed,
    EXPIRED: t.proposalExpired,
  };

  return (
    <article className="ml-9 rounded-xl border border-zinc-200 dark:border-zinc-700 p-3 text-sm">
      <p className="text-xs font-medium text-zinc-500 dark:text-zinc-400">{state[proposal.status]}</p>
      {isNote && pending ? (
        <>
          <label htmlFor={`proposal-${proposal.id}`} className="mt-1 block font-medium break-words">
            {t.proposalNote}: {String(proposal.payload.title ?? "")}
          </label>
          <textarea
            id={`proposal-${proposal.id}`}
            rows={4}
            maxLength={2000}
            value={text}
            onChange={(e) => setText(e.target.value)}
            className="mt-2 w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm outline-none focus:ring-2 focus:ring-[#25D366] dark:bg-zinc-900 dark:text-zinc-100"
          />
        </>
      ) : changes.length > 0 ? (
        <>
          <p className="mt-1 font-medium">
            {isSettings
              ? t.proposalSettingsTitle
              : proposal.kind === "RESTORE_INSTRUCTIONS"
                ? t.proposalRestoreTitle
                : t.proposalEditTitle}
          </p>
          <ul className="mt-2 max-h-80 space-y-3 overflow-y-auto">
            {changes.map((change, i) => (
              <li key={i} className="space-y-1">
                {change.field && (
                  <p className="font-medium">{fieldNames[change.field] ?? change.field}</p>
                )}
                {change.context !== undefined && (
                  <p className="text-xs text-zinc-500 dark:text-zinc-400 whitespace-pre-wrap break-words">
                    {change.context ? `${t.proposalWhere} «${change.context}»` : t.proposalAtStart}
                  </p>
                )}
                {(change.before || isSettings) && (
                  <Passage label={change.after || isSettings ? t.proposalBefore : t.proposalRemoved} text={isSettings ? change.before || t.proposalEmptyValue : shownText(change.before, change.after)} old />
                )}
                {(change.after || isSettings) && (
                  <Passage label={change.before || isSettings ? t.proposalAfter : t.proposalAdded} text={isSettings ? change.after || t.proposalEmptyValue : shownText(change.after, change.before)} />
                )}
              </li>
            ))}
          </ul>
        </>
      ) : (
        <p className="mt-1 whitespace-pre-wrap break-words">{proposal.summary}</p>
      )}
      {failed && (
        <p role="alert" className="mt-2 text-red-600 dark:text-red-400">{t.ownerThreadSendError}</p>
      )}
      {pending && (
        <div className="mt-3 flex flex-wrap gap-2">
          <button
            type="button"
            onClick={() => decide("approve")}
            disabled={busy || (isNote && !text.trim())}
            className="rounded-lg bg-[#25D366] px-4 py-2 font-medium text-[#052e16] hover:bg-[#1ebe5d] transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 dark:focus-visible:ring-offset-zinc-900 disabled:opacity-50"
          >
            {t.proposalApprove}
          </button>
          <button
            type="button"
            onClick={() => decide("decline")}
            disabled={busy}
            className="rounded-lg border border-zinc-200 dark:border-zinc-700 px-4 py-2 font-medium hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] disabled:opacity-50"
          >
            {t.proposalDecline}
          </button>
          {isText && (
            <button
              type="button"
              onClick={onTry}
              disabled={busy}
              className="rounded-lg px-3 py-2 font-medium text-green-700 dark:text-[#25D366] hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] disabled:opacity-50"
            >
              {t.proposalTry}
            </button>
          )}
        </div>
      )}
    </article>
  );
}

const lead = (text: string) => text.slice(0, text.length - text.trimStart().length);
const trail = (text: string) => (text.trim() ? text.slice(text.trimEnd().length) : "");

/** Marks line breaks and spaces around a passage when they change too: they are invisible otherwise. */
function shownText(text: string, other: string) {
  if (!text || !other || (lead(text) === lead(other) && trail(text) === trail(other))) return text;
  const mark = (space: string) => space.replace(/\r/g, "").replace(/\n/g, "↵").replace(/ /g, "␣").replace(/\t/g, "⇥");
  return mark(lead(text)) + text.trim() + mark(trail(text));
}

function Passage({ label, text, old = false }: { label: string; text: string; old?: boolean }) {
  return (
    <div
      className={`rounded-lg px-3 py-2 ${
        old ? "bg-zinc-100 text-zinc-600 dark:bg-zinc-800 dark:text-zinc-300" : "bg-green-50 text-green-950 dark:bg-green-950/40 dark:text-green-100"
      }`}
    >
      <p className="text-xs font-medium">{label}</p>
      <p className="whitespace-pre-wrap break-words">{text}</p>
    </div>
  );
}
