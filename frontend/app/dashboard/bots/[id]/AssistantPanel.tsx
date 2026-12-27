"use client";

import { useState, useSyncExternalStore } from "react";
import { useLanguage } from "@/lib/language-context";
import { translations } from "@/lib/translations";
import type { PetLook } from "@/lib/assistant-pets";
import TestChatPanel from "./TestChatPanel";
import OwnerThreadPanel from "./OwnerThreadPanel";

type Mode = "customer" | "owner";

/**
 * The two ways to talk to an assistant: as one of its customers (the stateless test chat) or as
 * its boss. Both stay mounted, so switching never loses a draft or a transcript.
 */
export default function AssistantPanel(props: {
  botId: string;
  botName: string;
  avatarUrl: string | null;
  pet?: PetLook | null;
  ownerUnread?: number;
  /** A new assistant with no channel opens on the owner thread, where its greeting is. */
  startOnOwner?: boolean;
}) {
  const { lang } = useLanguage();
  const t = translations[lang];
  const [chosen, setMode] = useState<Mode | null>(null);
  // Latched on mount: writing the first message must not flip the tab under the owner.
  const [startOnOwner] = useState(props.startOnOwner ?? false);
  // A waiting change to the instructions the owner is testing before approving it.
  const [trial, setTrial] = useState<string | null>(null);
  const [unread, setUnread] = useState(props.ownerUnread ?? 0);
  // Links that mean "ask your assistant" arrive with ?chat=owner.
  const linked = useSyncExternalStore(
    () => () => {},
    () => new URLSearchParams(window.location.search).get("chat"),
    () => null,
  );
  const mode: Mode = chosen ?? (linked === "owner" || linked === "customer" ? linked : startOnOwner ? "owner" : "customer");

  const tab = (value: Mode, label: string, count: number) => (
    <button
      type="button"
      role="tab"
      id={`assistant-tab-${value}`}
      aria-selected={mode === value}
      aria-controls={`assistant-mode-${value}`}
      onClick={() => setMode(value)}
      className={`flex-1 sm:flex-none inline-flex items-center justify-center gap-2 rounded-lg px-3 py-2 text-sm font-medium transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] ${
        mode === value
          ? "bg-white text-zinc-900 border border-zinc-200 dark:bg-zinc-800 dark:text-zinc-100 dark:border-zinc-700"
          : "border border-transparent text-zinc-500 dark:text-zinc-400 hover:text-zinc-900 dark:hover:text-zinc-100"
      }`}
    >
      {label}
      {count > 0 && (
        <span className="min-w-5 rounded-full bg-[#25D366] px-1.5 text-xs font-semibold leading-5 text-[#052e16]">
          {count}
          <span className="sr-only"> {t.ownerThreadUnread}</span>
        </span>
      )}
    </button>
  );

  return (
    <div>
      <div role="tablist" className="mb-2 flex gap-1 rounded-xl bg-zinc-100 p-1 dark:bg-zinc-900 sm:inline-flex">
        {tab("customer", t.assistantModeCustomer, 0)}
        {tab("owner", t.assistantModeOwner, mode === "owner" ? 0 : unread)}
      </div>
      <div role="tabpanel" id="assistant-mode-customer" aria-labelledby="assistant-tab-customer" hidden={mode !== "customer"}>
        <TestChatPanel key={trial ?? "live"} {...props} proposalId={trial} onLeaveTrial={() => setTrial(null)} />
      </div>
      <div role="tabpanel" id="assistant-mode-owner" aria-labelledby="assistant-tab-owner" hidden={mode !== "owner"}>
        <OwnerThreadPanel {...props} active={mode === "owner"} onRead={() => setUnread(0)} onTryAsCustomer={() => { setTrial(null); setMode("customer"); }} onTryProposal={(id) => { setTrial(id); setMode("customer"); }} />
      </div>
    </div>
  );
}
