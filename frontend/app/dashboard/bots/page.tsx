"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { useLanguage } from "@/lib/language-context";
import { translations } from "@/lib/translations";
import { IS_HR } from "@/lib/flavor";
import BotAvatar from "@/components/BotAvatar";
import { lookOf } from "@/lib/assistant-pets";
import ChannelChips from "@/components/ChannelChips";
import UnreadBadge from "@/components/UnreadBadge";

interface Bot {
  id: string;
  name: string;
  personality: string;
  status: string;
  avatarUrl: string | null;
  avatarMascot?: string | null;
  avatarHair?: string | null;
  avatarHairColor?: string | null;
  avatarGlasses?: string | null;
  instagramConnected?: boolean;
  ownerUnread?: number;
  _count: { conversations: number };
  createdAt: string;
}

export default function BotsPage() {
  // null = still loading, so the empty state never flashes before the fetch resolves.
  const [bots, setBots] = useState<Bot[] | null>(null);
  const { lang } = useLanguage();
  const t = translations[lang];

  useEffect(() => {
    fetch("/api/bots")
      .then((r) => r.json())
      .then((data) => setBots(Array.isArray(data) ? data : []))
      .catch(() => setBots([]));
  }, []);

  return (
    <div>
      <div className="flex items-center justify-between mb-6">
        <h1 className="text-2xl font-bold">{t.myBots}</h1>
        <Link
          href="/bots/new"
          className="bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 dark:focus-visible:ring-offset-zinc-950"
        >
          {t.createBot}
        </Link>
      </div>

      {bots === null ? (
        <div className="space-y-3" aria-hidden="true">
          {[0, 1, 2].map((i) => (
            <div
              key={i}
              className="flex items-center gap-4 bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-5"
            >
              <div className="w-12 h-12 rounded-full bg-zinc-100 dark:bg-zinc-800 animate-pulse motion-reduce:animate-none" />
              <div className="flex-1 space-y-2">
                <div className="h-3.5 w-32 rounded bg-zinc-100 dark:bg-zinc-800 animate-pulse motion-reduce:animate-none" />
                <div className="h-3 w-56 max-w-full rounded bg-zinc-100 dark:bg-zinc-800 animate-pulse motion-reduce:animate-none" />
              </div>
              <div className="h-6 w-20 rounded-full bg-zinc-100 dark:bg-zinc-800 animate-pulse motion-reduce:animate-none" />
            </div>
          ))}
        </div>
      ) : bots.length === 0 ? (
        <div className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-12 text-center">
          <p className="text-zinc-500 dark:text-zinc-400 mb-4">{t.noBotYet}</p>
          <Link
            href="/bots/new"
            className="text-green-700 dark:text-[#25D366] font-medium hover:underline"
          >
            {t.createFirstBot}
          </Link>
        </div>
      ) : (
        <div className="space-y-3">
          {bots.map((bot) => (
            <Link
              key={bot.id}
              href={`/bots/${bot.id}`}
              className="flex items-center gap-4 bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-5 hover:border-zinc-300 dark:hover:border-zinc-600 transition-colors"
            >
              <BotAvatar name={bot.name} avatarUrl={bot.avatarUrl} pet={lookOf(bot)} className="w-12 h-12" />
              <div className="flex-1 min-w-0">
                <p className="font-semibold truncate">
                    {bot.name}
                    <UnreadBadge count={bot.ownerUnread} />
                  </p>
                {!IS_HR && <p className="text-sm text-zinc-500 dark:text-zinc-400 line-clamp-1">{bot.personality}</p>}
                <ChannelChips
                  whatsapp={bot.status === "CONNECTED"}
                  instagram={!!bot.instagramConnected}
                  className="mt-1.5"
                />
              </div>
              <span className="shrink-0 text-sm text-zinc-400 dark:text-zinc-500">{bot._count.conversations} {t.chats}</span>
            </Link>
          ))}
        </div>
      )}
    </div>
  );
}
