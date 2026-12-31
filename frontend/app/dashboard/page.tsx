"use client";

import { useSession } from "next-auth/react";
import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { useLanguage } from "@/lib/language-context";
import { translations } from "@/lib/translations";
import BotAvatar from "@/components/BotAvatar";
import { lookOf } from "@/lib/assistant-pets";
import ChannelChips from "@/components/ChannelChips";
import UnreadBadge from "@/components/UnreadBadge";
import { IS_HR } from "@/lib/flavor";
import AdminFirst from "@/app/dashboard/AdminFirst";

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
  _count: { conversations: number; unreadConversations?: number };
}

// Trailing-7-day activity vs the previous 7 days; change fields are null without a baseline.
interface BotMetrics {
  botId: string;
  newCustomers: number;
  newCustomersChangePct: number | null;
  activeCustomers: number;
  activeCustomersChangePct: number | null;
  botHandledPct: number | null;
  botHandledChangePts: number | null;
  /** Threads paused right now (not windowed): a paused customer is getting no replies. */
  pausedConversations: number;
}

/** Signed delta line under a metric value; "—" when there is no baseline to compare against. */
function MetricDelta({ value, unit }: { value: number | null | undefined; unit: "%" | "pts" }) {
  if (value === null || value === undefined) {
    return <p className="text-xs text-zinc-400 dark:text-zinc-500">—</p>;
  }
  const rounded = Math.round(value);
  const tone =
    rounded > 0
      ? "text-green-700 dark:text-[#25D366]"
      : rounded < 0
        ? "text-red-600 dark:text-red-400"
        : "text-zinc-400 dark:text-zinc-500";
  return (
    <p className={`text-xs font-medium ${tone}`}>
      {rounded > 0 ? "+" : ""}
      {rounded}
      {unit}
    </p>
  );
}

export default function DashboardPage() {
  const { data: session } = useSession();
  // null = still loading; [] = loaded and empty. Keeps the empty state from flashing
  // before the fetch resolves and lets the stat cards show skeletons instead of zeros.
  const [bots, setBots] = useState<Bot[] | null>(null);
  // null = still loading (skeleton pulses); {} = loaded/failed with nothing to show ("—").
  const [metrics, setMetrics] = useState<Record<string, BotMetrics> | null>(null);
  const { lang } = useLanguage();
  const t = translations[lang];

  // An unreadable list is not an empty one: only an account known to have none is new.
  const [isNew, setIsNew] = useState(false);
  const loadBots = useCallback(() => {
    fetch("/api/bots")
      .then((r) => r.json())
      .then((data) => {
        setBots(Array.isArray(data) ? data : []);
        setIsNew(Array.isArray(data) && data.length === 0);
      })
      .catch(() => setBots((old) => old ?? []));
  }, []);

  useEffect(() => {
    loadBots();
    fetch("/api/bots/metrics")
      .then((r) => r.json())
      .then((data: BotMetrics[]) =>
        setMetrics(
          Array.isArray(data)
            ? Object.fromEntries(data.map((m) => [m.botId, m]))
            : {},
        ),
      )
      .catch(() => setMetrics({}));
  }, [loadBots]);

  const loading = bots === null;
  const list = bots ?? [];
  const skeleton = (
    <span
      className="mt-1 inline-block h-8 w-10 rounded bg-zinc-100 dark:bg-zinc-800 animate-pulse motion-reduce:animate-none"
      aria-hidden="true"
    />
  );

  const overview = (
    <div>
      <h1 className="text-xl md:text-2xl font-bold mb-4 md:mb-6">
        {t.welcome}{session?.user?.name ? `, ${session.user.name}` : ""}
      </h1>

      <div className="grid grid-cols-2 md:grid-cols-4 gap-2 md:gap-4 mb-6 md:mb-8">
        <div className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-3 md:p-5">
          <p className="text-xs md:text-sm text-zinc-500 dark:text-zinc-400">{t.totalBots}</p>
          {loading ? skeleton : <p className="text-2xl md:text-3xl font-bold mt-1">{list.length}</p>}
        </div>
        <div className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-3 md:p-5">
          <p className="text-xs md:text-sm text-zinc-500 dark:text-zinc-400">{t.connected}</p>
          {loading ? skeleton : (
            <p className="text-2xl md:text-3xl font-bold mt-1 text-green-700 dark:text-[#25D366]">
              {list.filter((b) => b.status === "CONNECTED").length}
            </p>
          )}
        </div>
        <div className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-3 md:p-5">
          <p className="text-xs md:text-sm text-zinc-500 dark:text-zinc-400">{t.conversations}</p>
          {loading ? skeleton : (
            <p className="text-2xl md:text-3xl font-bold mt-1">
              {list.reduce((sum, b) => sum + b._count.conversations, 0)}
            </p>
          )}
        </div>
        {(() => {
          const unread = list.reduce(
            (sum, b) => sum + (b._count.unreadConversations ?? 0),
            0,
          );
          // Clicking the alert takes you where the work is: the conversations page of the bot
          // with the most unread threads. With nothing unread there is nowhere useful to go.
          const target = list.reduce<Bot | null>(
            (best, b) =>
              (b._count.unreadConversations ?? 0) >
              (best?._count.unreadConversations ?? 0)
                ? b
                : best,
            null,
          );
          const body = (
            <>
              <p className="flex items-center gap-1.5 text-xs md:text-sm text-zinc-500 dark:text-zinc-400">
                {t.unreadConversations}
                {unread > 0 && (
                  <span className="relative flex h-2 w-2">
                    <span className="animate-ping absolute inline-flex h-full w-full rounded-full bg-amber-500 opacity-75" />
                    <span className="relative inline-flex rounded-full h-2 w-2 bg-amber-500" />
                  </span>
                )}
              </p>
              {loading ? skeleton : (
                <p
                  className={`text-2xl md:text-3xl font-bold mt-1 ${
                    unread > 0 ? "text-amber-600 dark:text-amber-400" : ""
                  }`}
                >
                  {unread}
                </p>
              )}
              <p className="mt-0.5 text-xs leading-tight text-zinc-400 dark:text-zinc-500">
                {unread > 0 ? `${t.unreadConversationsAlert} →` : t.unreadConversationsNone}
              </p>
            </>
          );
          return unread > 0 && target ? (
            <Link
              href={`/bots/${target.id}/conversations`}
              className="block rounded-xl border p-3 md:p-5 bg-amber-50 dark:bg-amber-900/20 border-amber-300 dark:border-amber-700 hover:border-amber-500 dark:hover:border-amber-400 transition-colors cursor-pointer"
            >
              {body}
            </Link>
          ) : (
            <div className="rounded-xl border p-3 md:p-5 bg-white dark:bg-zinc-900 border-zinc-100 dark:border-zinc-800">
              {body}
            </div>
          );
        })()}
      </div>

      <div className="flex items-center justify-between mb-3 md:mb-4">
        <h2 className="text-base md:text-lg font-semibold">
          {t.yourBots}
          <span className="ml-2 text-xs font-normal text-zinc-500 dark:text-zinc-400">
            {t.metricsWindowHint}
          </span>
        </h2>
        <Link
          href="/bots/new"
          className="bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 dark:focus-visible:ring-offset-zinc-950"
        >
          {t.createBot}
        </Link>
      </div>

      {loading ? (
        <div className="space-y-3" aria-hidden="true">
          {[0, 1].map((i) => (
            <div
              key={i}
              className="flex flex-col sm:flex-row bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-4 md:p-5 gap-4 sm:gap-6"
            >
              <div className="flex items-center gap-3 flex-1">
                <div className="w-10 h-10 rounded-full bg-zinc-100 dark:bg-zinc-800 animate-pulse motion-reduce:animate-none shrink-0" />
                <div className="space-y-2">
                  <div className="h-3.5 w-28 rounded bg-zinc-100 dark:bg-zinc-800 animate-pulse motion-reduce:animate-none" />
                  <div className="h-3 w-44 max-w-full rounded bg-zinc-100 dark:bg-zinc-800 animate-pulse motion-reduce:animate-none" />
                </div>
              </div>
              <div className="flex gap-6 border-t sm:border-t-0 sm:border-l border-zinc-100 dark:border-zinc-800 pt-3 sm:pt-0 sm:pl-6">
                {[0, 1, 2].map((m) => (
                  <div key={m} className="sm:w-24 space-y-2 py-1">
                    <div className="h-3 w-16 rounded bg-zinc-100 dark:bg-zinc-800 animate-pulse motion-reduce:animate-none" />
                    <div className="h-4 w-10 rounded bg-zinc-100 dark:bg-zinc-800 animate-pulse motion-reduce:animate-none" />
                  </div>
                ))}
              </div>
            </div>
          ))}
        </div>
      ) : list.length === 0 ? (
        <div className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-12 text-center">
          <p className="text-zinc-500 dark:text-zinc-400">{t.noBots}</p>
        </div>
      ) : (
        <div className="space-y-3">
          {list.map((bot) => {
            return (
              // The row's main link is a stretched overlay, so secondary anchors (metrics)
              // are positioned siblings that paint above it — nesting <a> in <a> is invalid.
              <div
                key={bot.id}
                className="relative flex flex-col sm:flex-row bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-4 md:p-5 gap-4 sm:gap-6 hover:border-zinc-300 dark:hover:border-zinc-600 transition-colors"
              >
                <Link
                  href={`/bots/${bot.id}`}
                  aria-label={bot.name}
                  className="absolute inset-0 rounded-xl focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]"
                />

                {/* Identity zone */}
                <div className="flex items-center gap-3 flex-1 min-w-0">
                  <BotAvatar name={bot.name} avatarUrl={bot.avatarUrl} pet={lookOf(bot)} className="w-10 h-10 text-sm" />
                  <div className="min-w-0">
                    <p className="font-semibold truncate">
                    {bot.name}
                    <UnreadBadge count={bot.ownerUnread} />
                  </p>
                    {!IS_HR && bot.personality && (
                      <p className="text-sm text-zinc-500 dark:text-zinc-400 line-clamp-1">
                        {bot.personality}
                      </p>
                    )}
                    <div className="mt-1.5 flex flex-wrap items-center gap-1.5">
                      <ChannelChips
                        whatsapp={bot.status === "CONNECTED"}
                        instagram={!!bot.instagramConnected}
                      />
                      {/* A paused customer is getting no replies — surface it here, not only
                          inside the thread. Sourced from the metrics aggregate (one grouped
                          query for all bots). Warning amber, never green (nothing is live);
                          hover darkens the text to amber-900 so the pill holds WCAG AA in the
                          light room (amber-700 on amber-200 is 4.03:1). The badge IS the next
                          action: it opens the bot's conversations, where the paused row
                          carries "Resume bot". `relative` lifts it above the row's stretched
                          overlay link so it stays clickable. */}
                      {(metrics?.[bot.id]?.pausedConversations ?? 0) > 0 && (
                        <Link
                          href={`/bots/${bot.id}/conversations`}
                          className="relative inline-block text-xs font-medium px-2 py-0.5 rounded-full bg-amber-100 text-amber-700 hover:bg-amber-200 hover:text-amber-900 dark:bg-amber-900/20 dark:text-amber-200 dark:hover:bg-amber-900/40 dark:hover:text-amber-100 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]"
                        >
                          {metrics?.[bot.id]?.pausedConversations} {t.pausedConversationsBadge}
                        </Link>
                      )}
                    </div>
                  </div>
                </div>

                {/* Metrics zone — new columns slot in here as more metrics ship */}
                <div className="grid grid-cols-3 gap-4 sm:flex sm:items-center sm:gap-6 border-t sm:border-t-0 sm:border-l border-zinc-100 dark:border-zinc-800 pt-3 sm:pt-0 sm:pl-6">
                  {(() => {
                    const m = metrics?.[bot.id];
                    const cell = "sm:w-24";
                    const label = "text-xs text-zinc-500 dark:text-zinc-400";
                    const value = "mt-0.5 text-base font-semibold";
                    if (metrics === null) {
                      return [0, 1, 2].map((i) => (
                        <div key={i} className={`${cell} space-y-2 py-1`} aria-hidden="true">
                          <div className="h-3 w-16 rounded bg-zinc-100 dark:bg-zinc-800 animate-pulse motion-reduce:animate-none" />
                          <div className="h-4 w-10 rounded bg-zinc-100 dark:bg-zinc-800 animate-pulse motion-reduce:animate-none" />
                        </div>
                      ));
                    }
                    return (
                      <>
                        <div className={cell}>
                          <p className={label}>{t.metricNewCustomers}</p>
                          <p className={value}>{m ? m.newCustomers : "—"}</p>
                          <MetricDelta value={m?.newCustomersChangePct} unit="%" />
                        </div>
                        <div className={cell}>
                          <p className={label}>{t.metricActiveCustomers}</p>
                          <p className={value}>{m ? m.activeCustomers : "—"}</p>
                          <MetricDelta value={m?.activeCustomersChangePct} unit="%" />
                        </div>
                        <div className={cell}>
                          <p className={label}>{t.metricBotHandled}</p>
                          <p className={value}>
                            {m?.botHandledPct != null ? `${Math.round(m.botHandledPct)}%` : "—"}
                          </p>
                          <MetricDelta value={m?.botHandledChangePts} unit="pts" />
                        </div>
                      </>
                    );
                  })()}
                </div>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );

  // A new owner meets the admin assistant first (spec admin-assistant-first).
  return isNew && !IS_HR ? <AdminFirst onAssistant={loadBots} fallback={overview} /> : overview;
}
