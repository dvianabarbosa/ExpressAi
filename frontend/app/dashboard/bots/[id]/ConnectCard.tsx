"use client";

import { useLanguage } from "@/lib/language-context";
import { translations } from "@/lib/translations";
import { ChannelLines, useChannelConnect, type Channel } from "./channel-connect";

export type ActionCard = "CONNECT_WHATSAPP" | "CONNECT_INSTAGRAM" | "CONNECT_GOOGLE";

const CHANNEL_OF: Record<ActionCard, Channel> = {
  CONNECT_WHATSAPP: "WHATSAPP",
  CONNECT_INSTAGRAM: "INSTAGRAM",
  CONNECT_GOOGLE: "GOOGLE",
};

/** A card under an assistant bubble. It keeps no state: it shows the channel's live one. */
export default function ConnectCard({ card, onTry }: { card: ActionCard; onTry?: () => void }) {
  const { lang } = useLanguage();
  const t = translations[lang];
  const channel = CHANNEL_OF[card];
  const state = useChannelConnect()[channel];
  const title =
    channel === "WHATSAPP"
      ? t.connectCardWhatsapp
      : channel === "INSTAGRAM"
        ? t.connectCardInstagram
        : t.connectCardGoogle;

  return (
    <div className="ml-9 max-w-[85%] rounded-xl border border-zinc-200 dark:border-zinc-700 p-3.5 text-sm">
      <p className="font-medium text-zinc-900 dark:text-zinc-100">{title}</p>
      {state.lines && <ChannelLines lines={state.lines} />}
      <div className="mt-2 flex flex-wrap items-center gap-2">
        {state.connected ? (
          <p className="font-medium text-green-700 dark:text-[#25D366]">
            <span aria-hidden="true">✓ </span>
            {t.connectCardDone}
          </p>
        ) : state.unavailable ? (
          <p className="text-xs text-zinc-500 dark:text-zinc-400">{state.unavailable}</p>
        ) : (
          <button
            type="button"
            onClick={state.start}
            disabled={state.connecting}
            className="rounded-lg bg-[#25D366] px-4 py-2 text-sm font-semibold text-[#052e16] hover:bg-[#1ebe5d] transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 dark:focus-visible:ring-offset-zinc-900 disabled:opacity-50"
          >
            {state.connecting
              ? channel === "GOOGLE"
                ? t.googleConnecting
                : t.coexistenceConnecting
              : channel === "GOOGLE"
                ? t.googleConnectButton
                : t.connectCardButton}
          </button>
        )}
        {onTry && (
          <button
            type="button"
            onClick={onTry}
            className="rounded-lg border border-zinc-200 dark:border-zinc-700 px-4 py-2 text-sm font-medium hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]"
          >
            {t.connectCardTry}
          </button>
        )}
      </div>
      {!state.connected && state.error && (
        <p role="alert" className="mt-2 text-xs text-red-600 dark:text-red-400">{state.error}</p>
      )}
    </div>
  );
}
