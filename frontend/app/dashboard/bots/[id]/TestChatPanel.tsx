"use client";

import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import { useLanguage } from "@/lib/language-context";
import { useInstanceFeatures } from "@/lib/instance-features";
import { translations } from "@/lib/translations";
import type { PetLook } from "@/lib/assistant-pets";
import BotAvatar from "@/components/BotAvatar";
import ChatText from "@/components/ChatText";

/**
 * The owner talks to their assistant as a customer would (spec assistant-test-chat). Works with no
 * channel connected. Stateless on the server: the transcript lives in this tab's sessionStorage
 * and the last {@link MAX_HISTORY} turns ride along with every message.
 */

type Turn = { role: "customer" | "assistant"; text: string };

const MAX_HISTORY = 20;
const MAX_CHARS = 2000;

/** A trial of proposed text keeps its own transcript: answers from two versions must not mix. */
function storageKey(botId: string, proposalId: string | null) {
  return `xai-test-chat:${botId}${proposalId ? `:${proposalId}` : ""}`;
}

function loadTranscript(botId: string, proposalId: string | null): Turn[] {
  try {
    const raw = sessionStorage.getItem(storageKey(botId, proposalId));
    const parsed = raw ? JSON.parse(raw) : [];
    return Array.isArray(parsed)
      ? parsed.filter(
          (t): t is Turn =>
            (t?.role === "customer" || t?.role === "assistant") && typeof t?.text === "string",
        )
      : [];
  } catch {
    return [];
  }
}

export default function TestChatPanel({
  botId,
  botName,
  avatarUrl,
  pet,
  proposalId = null,
  onLeaveTrial,
}: {
  botId: string;
  botName: string;
  avatarUrl: string | null;
  pet?: PetLook | null;
  /** Set while the owner tests instructions they have not approved. The text stays on the server. */
  proposalId?: string | null;
  onLeaveTrial?: () => void;
}) {
  const { lang } = useLanguage();
  const t = translations[lang];
  const [turns, setTurns] = useState<Turn[]>([]);
  const [draft, setDraft] = useState("");
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [capReached, setCapReached] = useState(false);
  // Disabled only on an explicit false: while the features load, or if they cannot be read, the
  // chat stays usable and the backend answers for itself.
  const aiOff = useInstanceFeatures()?.platformAi?.anthropic === false;
  const [loaded, setLoaded] = useState(false);
  const scrollRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLTextAreaElement>(null);

  // sessionStorage only exists in the browser; read it after mount.
  useEffect(() => {
    setTurns(loadTranscript(botId, proposalId));
    setLoaded(true);
  }, [botId, proposalId]);

  useEffect(() => {
    if (!loaded) return;
    try {
      sessionStorage.setItem(storageKey(botId, proposalId), JSON.stringify(turns));
    } catch {
      /* storage full or blocked: the chat still works for this page view */
    }
  }, [botId, proposalId, turns, loaded]);

  useEffect(() => {
    const el = scrollRef.current;
    if (el) el.scrollTop = el.scrollHeight;
  }, [turns, sending]);

  async function send(e?: React.FormEvent) {
    e?.preventDefault();
    const message = draft.trim();
    if (!message || sending) return;
    const history = turns.slice(-MAX_HISTORY);
    setTurns((prev) => [...prev, { role: "customer", text: message }]);
    setDraft("");
    setError(null);
    setCapReached(false);
    setSending(true);
    try {
      const res = await fetch(`/api/bots/${botId}/test-chat`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ history, message, proposalId: proposalId ?? undefined }),
      });
      const data = await res.json().catch(() => ({}));
      if (res.ok && typeof data.reply === "string") {
        setTurns((prev) => [...prev, { role: "assistant", text: data.reply }]);
      } else {
        unsend(message);
        if (res.status === 429) {
          const seconds = Number(data.retryAfterSeconds) || 60;
          setError(t.testChatRateLimited.replace("{seconds}", String(seconds)));
        } else if (res.status === 402) {
          setError(t.testChatCapReached);
          setCapReached(true);
        } else if (proposalId && (res.status === 409 || res.status === 404)) {
          setError(t.testChatDraftDecided);
        } else {
          setError(t.testChatError);
        }
      }
    } catch {
      unsend(message);
      setError(t.testChatError);
    } finally {
      setSending(false);
      inputRef.current?.focus();
    }
  }

  // An unanswered message must not stay in the transcript: it would ride along as history the
  // assistant never saw. Take it back out and return it to the input so a retry is one keypress.
  function unsend(message: string) {
    setTurns((prev) => {
      const last = prev[prev.length - 1];
      return last?.role === "customer" && last.text === message ? prev.slice(0, -1) : prev;
    });
    setDraft((d) => d || message);
  }

  function clear() {
    setTurns([]);
    setError(null);
    setCapReached(false);
    inputRef.current?.focus();
  }

  return (
    <section
      aria-labelledby="test-chat-title"
      className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 flex flex-col"
    >
      <header className="flex items-start gap-3 px-4 pt-4 pb-3 border-b border-zinc-100 dark:border-zinc-800 sm:px-6">
        <div className="min-w-0 flex-1">
          <h2 id="test-chat-title" className="font-semibold">
            {t.testChatTitle}
          </h2>
          <p className="mt-0.5 text-xs text-zinc-500 dark:text-zinc-400">{t.testChatNotice}</p>
        </div>
        {turns.length > 0 && (
          <button
            type="button"
            onClick={clear}
            className="shrink-0 text-sm font-medium text-zinc-500 dark:text-zinc-400 hover:text-zinc-900 dark:hover:text-zinc-100 rounded px-1 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]"
          >
            {t.testChatClear}
          </button>
        )}
      </header>

      {proposalId && (
        <div role="status" className="flex flex-wrap items-center gap-x-3 gap-y-1 bg-amber-50 px-4 py-2 text-sm text-amber-900 dark:bg-amber-950/40 dark:text-amber-100 sm:px-6">
          <p className="min-w-0 flex-1 basis-60">{t.testChatDraftNotice}</p>
          <button
            type="button"
            onClick={onLeaveTrial}
            className="min-h-[2.75rem] shrink-0 rounded font-medium underline underline-offset-2 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]"
          >
            {t.testChatDraftLeave}
          </button>
        </div>
      )}

      <div
        ref={scrollRef}
        className="h-[22rem] overflow-y-auto px-4 py-4 space-y-3 sm:px-6"
        aria-live="polite"
        aria-busy={sending}
      >
        {turns.length === 0 && !sending && (
          <div className="h-full flex flex-col items-center justify-center text-center gap-3">
            <BotAvatar name={botName} avatarUrl={avatarUrl} pet={pet} className="w-14 h-14" />
            <p className="max-w-xs text-sm text-zinc-500 dark:text-zinc-400">{t.testChatEmpty}</p>
          </div>
        )}
        {turns.map((turn, i) =>
          turn.role === "customer" ? (
            <div key={i} className="flex justify-end">
              <p
                className="max-w-[85%] whitespace-pre-wrap break-words rounded-2xl rounded-br-md bg-zinc-900 text-zinc-50 dark:bg-zinc-100 dark:text-zinc-900 px-3.5 py-2 text-sm"
                aria-label={t.testChatYou}
              >
                {turn.text}
              </p>
            </div>
          ) : (
            <div key={i} className="flex items-end gap-2">
              <BotAvatar name={botName} avatarUrl={avatarUrl} pet={pet} className="w-7 h-7" />
              <p className="max-w-[85%] whitespace-pre-wrap break-words rounded-2xl rounded-bl-md bg-zinc-100 text-zinc-900 dark:bg-zinc-800 dark:text-zinc-100 px-3.5 py-2 text-sm">
                <ChatText content={turn.text} />
              </p>
            </div>
          ),
        )}
        {sending && (
          <div className="flex items-end gap-2" role="status">
            <BotAvatar name={botName} avatarUrl={avatarUrl} pet={pet} className="w-7 h-7" />
            <span className="sr-only">{t.testChatTyping}</span>
            <span className="inline-flex gap-1 rounded-2xl rounded-bl-md bg-zinc-100 dark:bg-zinc-800 px-3.5 py-3" aria-hidden="true">
              <span className="test-chat-dot h-1.5 w-1.5 rounded-full bg-zinc-400" />
              <span className="test-chat-dot h-1.5 w-1.5 rounded-full bg-zinc-400 [animation-delay:150ms]" />
              <span className="test-chat-dot h-1.5 w-1.5 rounded-full bg-zinc-400 [animation-delay:300ms]" />
            </span>
          </div>
        )}
      </div>

      {error && (
        <p role="alert" className="mx-4 mb-2 text-sm text-red-600 dark:text-red-400 sm:mx-6">
          {error}
          {capReached && (
            <>
              {" "}
              <Link
                href="/dashboard/billing"
                className="inline-flex min-h-[44px] items-center font-medium underline underline-offset-2 rounded focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]"
              >
                {t.testChatSeePlan}
              </Link>
            </>
          )}
        </p>
      )}

      {aiOff && (
        <p
          id="test-chat-ai-off"
          role="status"
          className="mx-4 mb-2 text-sm text-amber-800 dark:text-amber-200 sm:mx-6"
        >
          {t.featureOffAi}
        </p>
      )}

      <form onSubmit={send} className="flex items-end gap-2 border-t border-zinc-100 dark:border-zinc-800 p-3 sm:px-6">
        <label htmlFor="test-chat-input" className="sr-only">
          {t.testChatPlaceholder}
        </label>
        <textarea
          id="test-chat-input"
          ref={inputRef}
          rows={1}
          maxLength={MAX_CHARS}
          disabled={aiOff}
          aria-describedby={aiOff ? "test-chat-ai-off" : undefined}
          value={draft}
          onChange={(e) => setDraft(e.target.value)}
          onKeyDown={(e) => {
            if (e.key === "Enter" && !e.shiftKey && !e.nativeEvent.isComposing) {
              e.preventDefault();
              send();
            }
          }}
          placeholder={t.testChatPlaceholder}
          className="min-h-[2.75rem] max-h-32 flex-1 resize-none border border-zinc-200 dark:border-zinc-700 rounded-lg px-3.5 py-2.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
        />
        <button
          type="submit"
          disabled={sending || aiOff || !draft.trim()}
          className="h-11 shrink-0 rounded-lg bg-[#25D366] px-4 text-sm font-semibold text-[#052e16] hover:bg-[#1ebe5d] transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 dark:focus-visible:ring-offset-zinc-900 disabled:opacity-50"
        >
          {t.testChatSend}
        </button>
      </form>
    </section>
  );
}
