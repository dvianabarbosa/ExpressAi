"use client";

import { createContext, useContext } from "react";

export type Channel = "WHATSAPP" | "INSTAGRAM" | "GOOGLE";

/** One tool a connection brings (Google: Calendar, Email), shown on its card. */
export type ChannelLine = { label: string; text: string; done: boolean };

export type ChannelState = {
  /** For Google: everything it would connect is connected, so the card offers nothing more. */
  connected: boolean;
  /** The per-tool state behind a combined connection. */
  lines?: ChannelLine[];
  /** Why this channel cannot be connected right now, or null when it can. */
  unavailable: string | null;
  connecting: boolean;
  error: string | null;
  start: () => void;
};

const ChannelConnectContext = createContext<Record<Channel, ChannelState> | null>(null);

/** The page owns each connect flow; owner-thread cards and the pet drop reach it through here. */
export function ChannelConnectProvider({
  channels,
  children,
}: {
  channels: Record<Channel, ChannelState>;
  children: React.ReactNode;
}) {
  return <ChannelConnectContext.Provider value={channels}>{children}</ChannelConnectContext.Provider>;
}

export function useChannelConnect() {
  const channels = useContext(ChannelConnectContext);
  if (!channels) throw new Error("useChannelConnect needs a ChannelConnectProvider");
  return channels;
}

/** The tools a combined connection brings, each with its own live state. */
export function ChannelLines({ lines }: { lines: ChannelLine[] }) {
  return (
    <ul className="mt-2 space-y-1 text-sm">
      {lines.map((line) => (
        <li key={line.label} className="flex items-baseline gap-2">
          <span
            aria-hidden="true"
            className={line.done ? "text-green-700 dark:text-[#25D366]" : "text-zinc-400"}
          >
            {line.done ? "✓" : "–"}
          </span>
          <span className="font-medium text-zinc-800 dark:text-zinc-100">{line.label}</span>
          <span className="text-zinc-500 dark:text-zinc-400">{line.text}</span>
        </li>
      ))}
    </ul>
  );
}
