"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import Link from "next/link";
import { useLanguage } from "@/lib/language-context";
import { translations } from "@/lib/translations";
import type { PetLook } from "@/lib/assistant-pets";
import BotAvatar from "@/components/BotAvatar";
import ChatText from "@/components/ChatText";
import ProposalCard, { type Proposal } from "./ProposalCard";
import ConnectCard, { type ActionCard } from "./ConnectCard";

/**
 * "Ask about your business": the persisted conversation between the owner and their assistant.
 * A message is stored at once and answered later, so the panel polls: every 3 s while a reply is
 * being written, every 15 s otherwise, and not at all while the tab is hidden.
 */

type Message = { id: string; role: "owner" | "assistant"; content: string; createdAt: string; actionCard?: ActionCard | null };

type Thread = {
  messages: Message[];
  proposals: Proposal[];
  unread: number;
  working: boolean;
  briefEmail: boolean;
  urgentEmail: boolean;
};

const MAX_CHARS = 2000;
const BUSY_POLL_MS = 3_000;
const IDLE_POLL_MS = 15_000;

export const OWNER_READ_EVENT = "xai-owner-read";

export default function OwnerThreadPanel({
  botId,
  botName,
  avatarUrl,
  pet,
  active,
  onRead,
  onTryAsCustomer,
  onTryProposal,
}: {
  botId: string;
  botName: string;
  avatarUrl: string | null;
  pet?: PetLook | null;
  active: boolean;
  onRead: () => void;
  onTryAsCustomer: () => void;
  onTryProposal: (proposalId: string) => void;
}) {
  const { lang } = useLanguage();
  const t = translations[lang];
  const [thread, setThread] = useState<Thread | null>(null);
  const [loadFailed, setLoadFailed] = useState(false);
  const [draft, setDraft] = useState("");
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const scrollRef = useRef<HTMLDivElement>(null);
  const lastId = useRef<string | null>(null);
  const onReadRef = useRef(onRead);
  onReadRef.current = onRead;
  const base = `/api/bots/${botId}/owner-thread`;

  const refresh = useCallback(async () => {
    try {
      const after = lastId.current ? `?after=${encodeURIComponent(lastId.current)}` : "";
      const res = await fetch(base + after);
      if (!res.ok) throw new Error();
      const data: Thread = await res.json();
      setLoadFailed(false);
      setThread((prev) => {
        const known = new Set(prev?.messages.map((m) => m.id));
        const messages = [...(prev?.messages ?? []), ...data.messages.filter((m) => !known.has(m.id))];
        lastId.current = messages.at(-1)?.id ?? null;
        return { ...data, messages };
      });
      if (data.unread > 0) {
        await fetch(`${base}/read`, { method: "POST" });
        window.dispatchEvent(new Event(OWNER_READ_EVENT));
      }
      onReadRef.current();
    } catch {
      setLoadFailed(true);
    }
  }, [base]);

  const working = thread?.working ?? false;

  useEffect(() => {
    if (!active) return;
    let timer: ReturnType<typeof setTimeout> | undefined;
    let stopped = false;
    const tick = async () => {
      clearTimeout(timer);
      if (document.hidden) return;
      await refresh();
      if (!stopped) timer = setTimeout(tick, working ? BUSY_POLL_MS : IDLE_POLL_MS);
    };
    const onVisible = () => {
      if (!document.hidden) tick();
    };
    tick();
    document.addEventListener("visibilitychange", onVisible);
    return () => {
      stopped = true;
      clearTimeout(timer);
      document.removeEventListener("visibilitychange", onVisible);
    };
  }, [active, working, refresh]);

  const messageCount = thread?.messages.length ?? 0;
  const proposalCount = thread?.proposals.length ?? 0;
  useEffect(() => {
    const el = scrollRef.current;
    if (el && active) el.scrollTop = el.scrollHeight;
  }, [active, messageCount, proposalCount, working]);

  async function send(e?: React.FormEvent) {
    e?.preventDefault();
    const text = draft.trim();
    if (!text || sending) return;
    setSending(true);
    setError(null);
    try {
      const res = await fetch(`${base}/messages`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ text }),
      });
      if (!res.ok) throw new Error();
      const message: Message = await res.json();
      setDraft("");
      setThread((prev) =>
        prev ? { ...prev, messages: [...prev.messages, message], working: true } : prev,
      );
      lastId.current = message.id;
    } catch {
      setError(t.ownerThreadSendError);
    } finally {
      setSending(false);
    }
  }

  async function reset() {
    if (!window.confirm(t.ownerThreadResetConfirm)) return;
    setError(null);
    const res = await fetch(`${base}/reset`, { method: "POST" }).catch(() => null);
    if (!res?.ok) setError(t.ownerThreadSendError);
    await refresh();
  }

  async function chooseEmails(brief: boolean, urgent: boolean) {
    const before = thread;
    setThread((prev) => (prev ? { ...prev, briefEmail: brief, urgentEmail: urgent } : prev));
    const res = await fetch(`${base}/emails`, {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ brief, urgent }),
    }).catch(() => null);
    if (!res?.ok) {
      setThread(before);
      setError(t.ownerThreadSendError);
    }
  }

  // Messages and proposal cards share one timeline.
  const items = [
    ...(thread?.messages ?? []).map((m) => ({ at: m.createdAt, message: m, proposal: undefined })),
    ...(thread?.proposals ?? []).map((p) => ({ at: p.createdAt, message: undefined, proposal: p })),
  ].sort((a, b) => Date.parse(a.at) - Date.parse(b.at));

  const avatar = (
    <BotAvatar name={botName} avatarUrl={avatarUrl} pet={pet} className="w-7 h-7" />
  );

  return (
    <section
      aria-labelledby="owner-thread-title"
      className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 flex flex-col"
    >
      <header className="flex items-start gap-3 px-4 pt-4 pb-3 border-b border-zinc-100 dark:border-zinc-800 sm:px-6">
        <div className="min-w-0 flex-1">
          <h2 id="owner-thread-title" className="font-semibold">
            {t.assistantModeOwner}
          </h2>
          <p className="mt-0.5 text-xs text-zinc-500 dark:text-zinc-400">{t.ownerThreadNotice}</p>
          <Link
            href={`/bots/${botId}/settings?tab=integrations`}
            className="mt-1 inline-block rounded text-xs font-medium text-green-700 hover:underline dark:text-[#25D366] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]"
          >
            {t.ownerThreadLinkPhone}
          </Link>
        </div>
        {messageCount > 0 && (
          <button
            type="button"
            onClick={reset}
            className="shrink-0 text-sm font-medium text-zinc-500 dark:text-zinc-400 hover:text-zinc-900 dark:hover:text-zinc-100 rounded px-1 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]"
          >
            {t.ownerThreadReset}
          </button>
        )}
      </header>

      <div
        ref={scrollRef}
        className="h-[28rem] overflow-y-auto px-4 py-4 space-y-3 sm:px-6"
        aria-live="polite"
        aria-busy={working}
      >
        {thread && items.length === 0 && (
          <div className="h-full flex flex-col items-center justify-center text-center gap-3">
            <BotAvatar name={botName} avatarUrl={avatarUrl} pet={pet} className="w-14 h-14" />
            <p className="max-w-xs text-sm text-zinc-500 dark:text-zinc-400">{t.ownerThreadEmpty}</p>
          </div>
        )}
        {items.map(({ message, proposal }) =>
          proposal ? (
            <ProposalCard key={proposal.id} botId={botId} proposal={proposal} onDecided={refresh} onTry={() => onTryProposal(proposal.id)} />
          ) : message!.role === "owner" ? (
            <div key={message!.id} className="flex justify-end">
              <p className="max-w-[85%] whitespace-pre-wrap break-words rounded-2xl rounded-br-md bg-zinc-900 text-zinc-50 dark:bg-zinc-100 dark:text-zinc-900 px-3.5 py-2 text-sm">
                {message!.content}
              </p>
            </div>
          ) : (
            <div key={message!.id} className="space-y-2">
              <div className="flex items-end gap-2">
                {avatar}
                <p className="max-w-[85%] whitespace-pre-wrap break-words rounded-2xl rounded-bl-md bg-zinc-100 text-zinc-900 dark:bg-zinc-800 dark:text-zinc-100 px-3.5 py-2 text-sm">
                  <ChatText content={message!.content} />
                </p>
              </div>
              {message!.actionCard && (
                // Only the greeting opens a thread with a card, and only it offers the test chat.
                <ConnectCard
                  card={message!.actionCard}
                  onTry={message!.id === thread?.messages[0]?.id ? onTryAsCustomer : undefined}
                />
              )}
            </div>
          ),
        )}
        {working && (
          <div className="flex items-end gap-2" role="status">
            {avatar}
            <span className="sr-only">{t.testChatTyping}</span>
            <span className="inline-flex gap-1 rounded-2xl rounded-bl-md bg-zinc-100 dark:bg-zinc-800 px-3.5 py-3" aria-hidden="true">
              <span className="test-chat-dot h-1.5 w-1.5 rounded-full bg-zinc-400" />
              <span className="test-chat-dot h-1.5 w-1.5 rounded-full bg-zinc-400 [animation-delay:150ms]" />
              <span className="test-chat-dot h-1.5 w-1.5 rounded-full bg-zinc-400 [animation-delay:300ms]" />
            </span>
          </div>
        )}
      </div>

      {(error || loadFailed) && (
        <p role="alert" className="mx-4 mb-2 text-sm text-red-600 dark:text-red-400 sm:mx-6">
          {error ?? t.ownerThreadLoadError}
        </p>
      )}

      <form onSubmit={send} className="flex items-end gap-2 border-t border-zinc-100 dark:border-zinc-800 p-3 sm:px-6">
        <label htmlFor="owner-thread-input" className="sr-only">
          {t.ownerThreadPlaceholder}
        </label>
        <textarea
          id="owner-thread-input"
          rows={1}
          maxLength={MAX_CHARS}
          value={draft}
          onChange={(e) => setDraft(e.target.value)}
          onKeyDown={(e) => {
            if (e.key === "Enter" && !e.shiftKey && !e.nativeEvent.isComposing) {
              e.preventDefault();
              send();
            }
          }}
          placeholder={t.ownerThreadPlaceholder}
          className="min-h-[2.75rem] max-h-32 flex-1 resize-none border border-zinc-200 dark:border-zinc-700 rounded-lg px-3.5 py-2.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
        />
        <button
          type="submit"
          disabled={sending || !draft.trim()}
          className="h-11 shrink-0 rounded-lg bg-[#25D366] px-4 text-sm font-semibold text-[#052e16] hover:bg-[#1ebe5d] transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 dark:focus-visible:ring-offset-zinc-900 disabled:opacity-50"
        >
          {t.testChatSend}
        </button>
      </form>

      {thread && (
        <fieldset className="flex flex-wrap gap-x-5 gap-y-2 border-t border-zinc-100 dark:border-zinc-800 px-4 py-3 text-sm text-zinc-600 dark:text-zinc-300 sm:px-6">
          <legend className="sr-only">{t.ownerThreadEmails}</legend>
          <label className="flex items-center gap-2">
            <input
              type="checkbox"
              className="h-4 w-4 accent-[#25D366]"
              checked={thread.briefEmail}
              onChange={(e) => chooseEmails(e.target.checked, thread.urgentEmail)}
            />
            {t.ownerThreadBriefEmail}
          </label>
          <label className="flex items-center gap-2">
            <input
              type="checkbox"
              className="h-4 w-4 accent-[#25D366]"
              checked={thread.urgentEmail}
              onChange={(e) => chooseEmails(thread.briefEmail, e.target.checked)}
            />
            {t.ownerThreadUrgentEmail}
          </label>
        </fieldset>
      )}
    </section>
  );
}
