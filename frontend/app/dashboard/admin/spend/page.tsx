"use client";

import { Fragment, useEffect, useMemo, useState } from "react";

// Operator tool (English only): what each account costs us in provider API spend.

interface Amounts {
  today: number;
  last7: number;
  last30: number;
  monthToDate: number;
}

interface Account {
  userId: string;
  email: string | null;
  plan: string | null;
  bots: string[];
  total: Amounts;
  /** The backfilled part of `total`: replies sent before metering went live. */
  estimated: Amounts;
  byFeature30d: Record<string, number>;
  voiceMinutes30d: number;
  /** What the account's own AI keys paid, from before they were removed. In none of the figures above. */
  ownerPaid: Amounts;
}

interface SpendReport {
  generatedAt: string;
  platform: Amounts;
  estimated: Amounts;
  unattributed: Amounts;
  accounts: Account[];
  /** What owners' own AI keys paid, from before they were removed. Apart from `platform`, which is
   *  what we paid. */
  ownerPaid: Amounts;
}

type SortKey = "today" | "last7" | "last30" | "monthToDate";

const COLUMNS: { key: SortKey; label: string }[] = [
  { key: "today", label: "Today" },
  { key: "last7", label: "7 days" },
  { key: "last30", label: "30 days" },
  { key: "monthToDate", label: "This month" },
];

const FEATURE_LABELS: Record<string, string> = {
  CHAT: "Customer chat",
  OWNER_AGENT: "Owner agent",
  OWNER_TASK: "Owner background tasks",
  OWNER_READ: "Delegated reading",
  OWNER_WAKE: "Supervisor wakes",
  WEBSITE_KNOWLEDGE: "Website brief",
  INSTAGRAM_LAB: "Instagram Lab (text)",
  IMAGE: "Images (Gemini)",
  TRANSCRIPTION: "Voice notes",
  VOICEMAIL_TTS: "Voicemail audio",
  CLAIM_CHECK: "Claim checks",
  VOICE_CALL: "Voice calls (est.)",
};

function usd(value: number) {
  return value < 0.01 && value > 0 ? "<$0.01" : `$${value.toFixed(2)}`;
}

/** An amount that is partly or wholly backfilled estimate gets a leading "~". */
function amount(total: number, estimated: number) {
  return estimated > 0 ? `~${usd(total)}` : usd(total);
}

export default function SpendPage() {
  const [report, setReport] = useState<SpendReport | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [sort, setSort] = useState<SortKey>("last30");
  const [open, setOpen] = useState<string | null>(null);

  useEffect(() => {
    fetch("/api/admin/spend")
      .then(async (res) => {
        if (res.status === 403) throw new Error("This page is for the platform operator only.");
        if (!res.ok) throw new Error(`Could not load spend (HTTP ${res.status}).`);
        return res.json();
      })
      .then(setReport)
      .catch((e: Error) => setError(e.message));
  }, []);

  const accounts = useMemo(
    () => [...(report?.accounts ?? [])].sort((a, b) => b.total[sort] - a.total[sort]),
    [report, sort],
  );

  if (error) {
    return <p className="text-sm text-red-600 dark:text-red-400">{error}</p>;
  }
  if (!report) {
    return <p className="text-sm text-zinc-500 dark:text-zinc-400">Loading…</p>;
  }

  return (
    <div className="max-w-5xl">
      <h1 className="text-xl md:text-2xl font-bold">Account spend</h1>
      <p className="mt-1 mb-6 text-sm text-zinc-500 dark:text-zinc-400">
        Provider API cost per account, in USD. Today and this month follow Madrid time. Voice
        calls are estimated from call minutes. Amounts marked ~ include estimates for AI replies
        sent before metering started on 25 Sep 2026. Everything on this page is what we paid;
        spend that owners&apos; own AI keys paid before they were removed is shown apart, and
        only for periods that have any.
      </p>

      <div className="grid grid-cols-2 md:grid-cols-4 gap-3 mb-6">
        {COLUMNS.map((c) => (
          <div
            key={c.key}
            className="rounded-xl border border-zinc-100 dark:border-zinc-800 bg-white dark:bg-zinc-900 p-4"
          >
            <p className="text-xs text-zinc-500 dark:text-zinc-400">{c.label}</p>
            <p className="mt-1 text-xl font-semibold tabular-nums">
              {amount(report.platform[c.key], report.estimated[c.key])}
            </p>
            {report.estimated[c.key] > 0 && (
              <p className="text-xs text-zinc-400">{usd(report.estimated[c.key])} estimated</p>
            )}
          </div>
        ))}
      </div>

      {report.ownerPaid.last30 > 0 && (
        <p className="mb-6 text-sm text-zinc-500 dark:text-zinc-400">
          Paid by owners&apos; own AI keys (history), not by us: {usd(report.ownerPaid.today)} today ·{" "}
          {usd(report.ownerPaid.last7)} in 7 days · {usd(report.ownerPaid.last30)} in 30 days ·{" "}
          {usd(report.ownerPaid.monthToDate)} this month.
        </p>
      )}

      {report.unattributed.last30 > 0 && (
        <div className="mb-6 rounded-xl border border-amber-200 dark:border-amber-800 bg-amber-50 dark:bg-amber-900/20 px-4 py-3 text-sm text-amber-800 dark:text-amber-200">
          {usd(report.unattributed.last30)} in the last 30 days was not attributed to any
          account — a paid call ran outside an attribution scope.
        </div>
      )}

      {accounts.length === 0 ? (
        <p className="text-sm text-zinc-500 dark:text-zinc-400">No metered spend yet.</p>
      ) : (
        <div className="overflow-x-auto rounded-xl border border-zinc-100 dark:border-zinc-800 bg-white dark:bg-zinc-900">
          <table className="w-full text-sm">
            <thead>
              <tr className="border-b border-zinc-100 dark:border-zinc-800 text-left text-xs text-zinc-500 dark:text-zinc-400">
                <th className="px-4 py-3 font-medium">Account</th>
                {COLUMNS.map((c) => (
                  <th key={c.key} className="px-4 py-3 font-medium text-right">
                    <button
                      type="button"
                      onClick={() => setSort(c.key)}
                      className={sort === c.key ? "text-zinc-900 dark:text-zinc-100 underline" : "hover:text-zinc-700 dark:hover:text-zinc-200"}
                      aria-pressed={sort === c.key}
                    >
                      {c.label}
                    </button>
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {accounts.map((a) => (
                <Fragment key={a.userId}>
                  <tr
                    className="border-b border-zinc-100 dark:border-zinc-800 last:border-0 cursor-pointer hover:bg-zinc-50 dark:hover:bg-zinc-800/50"
                    onClick={() => setOpen(open === a.userId ? null : a.userId)}
                  >
                    <td className="px-4 py-3">
                      <p className="font-medium break-all">{a.email ?? a.userId}</p>
                      <p className="text-xs text-zinc-500 dark:text-zinc-400">
                        {a.plan ?? "—"} · {a.bots.join(", ") || "no bots"}
                      </p>
                    </td>
                    {COLUMNS.map((c) => (
                      <td key={c.key} className="px-4 py-3 text-right tabular-nums">
                        {amount(a.total[c.key], a.estimated[c.key])}
                      </td>
                    ))}
                  </tr>
                  {open === a.userId && (
                    <tr className="border-b border-zinc-100 dark:border-zinc-800 bg-zinc-50 dark:bg-zinc-950/40">
                      <td colSpan={5} className="px-4 py-3">
                        <p className="mb-2 text-xs font-medium text-zinc-500 dark:text-zinc-400">
                          Last 30 days by feature
                        </p>
                        {a.estimated.last30 > 0 && (
                          <p className="mb-2 text-xs text-zinc-500 dark:text-zinc-400">
                            {usd(a.estimated.last30)} of this is estimated from replies sent
                            before metering; the rest was measured.
                          </p>
                        )}
                        {a.ownerPaid.last30 > 0 && (
                          <p className="mb-2 text-xs text-zinc-500 dark:text-zinc-400">
                            Not included: {usd(a.ownerPaid.last30)} in the last 30 days paid by
                            their own AI keys.
                          </p>
                        )}
                        <ul className="grid gap-1 sm:grid-cols-2">
                          {Object.entries(a.byFeature30d).map(([feature, cost]) => (
                            <li key={feature} className="flex justify-between gap-4">
                              <span>
                                {FEATURE_LABELS[feature] ?? feature}
                                {feature === "VOICE_CALL" && ` · ${a.voiceMinutes30d} min`}
                              </span>
                              <span className="tabular-nums">{usd(cost)}</span>
                            </li>
                          ))}
                        </ul>
                      </td>
                    </tr>
                  )}
                </Fragment>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <p className="mt-4 text-xs text-zinc-400">
        Generated {new Date(report.generatedAt).toLocaleString()}
      </p>
    </div>
  );
}
