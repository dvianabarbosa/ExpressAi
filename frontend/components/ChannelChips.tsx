"use client";

import { useLanguage } from "@/lib/language-context";
import { translations } from "@/lib/translations";

/**
 * Where an assistant is live (spec assistant-workspace): one chip per connected channel instead
 * of a single connected/disconnected status. No channel is neutral information, never an error —
 * an assistant is complete without one. The green dot is the "live" state the One Signal Rule
 * allows; the chip itself stays zinc.
 */
export default function ChannelChips({
  whatsapp,
  instagram,
  className = "",
}: {
  whatsapp: boolean;
  instagram: boolean;
  className?: string;
}) {
  const { lang } = useLanguage();
  const t = translations[lang];
  const live = [
    whatsapp ? t.channelWhatsapp : null,
    instagram ? t.channelInstagram : null,
  ].filter((x): x is string => x !== null);

  if (live.length === 0) {
    return (
      <span className={`text-xs text-zinc-500 dark:text-zinc-400 ${className}`}>{t.noChannelYet}</span>
    );
  }
  return (
    <span className={`inline-flex flex-wrap gap-1.5 ${className}`}>
      {live.map((name) => (
        <span
          key={name}
          className="inline-flex items-center gap-1.5 rounded-full border border-zinc-200 dark:border-zinc-700 px-2 py-0.5 text-xs font-medium text-zinc-700 dark:text-zinc-200"
        >
          <span className="h-1.5 w-1.5 rounded-full bg-[#25D366]" aria-hidden="true" />
          {name}
        </span>
      ))}
    </span>
  );
}
