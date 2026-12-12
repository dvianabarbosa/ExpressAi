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
    | "ADD_KNOWLEDGE_ENTRY";
  summary: string;
  status: "PENDING" | "EXECUTING" | "EXECUTED" | "CANCELLED" | "FAILED" | "EXPIRED";
  payload: Record<string, unknown>;
  createdAt: string;
};

/** Something the assistant may not do on its own. Nothing runs until Approve. */
export default function ProposalCard({
  botId,
  proposal,
  onDecided,
}: {
  botId: string;
  proposal: Proposal;
  onDecided: () => void;
}) {
  const { lang } = useLanguage();
  const t = translations[lang];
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
      ) : (
        <p className="mt-1 whitespace-pre-wrap break-words">{proposal.summary}</p>
      )}
      {failed && (
        <p role="alert" className="mt-2 text-red-600 dark:text-red-400">{t.ownerThreadSendError}</p>
      )}
      {pending && (
        <div className="mt-3 flex gap-2">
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
        </div>
      )}
    </article>
  );
}
