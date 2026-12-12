"use client";

import Link from "next/link";
import { useCallback, useEffect, useState } from "react";
import { useLanguage, pick, type Lang } from "@/lib/language-context";
import { translations } from "@/lib/translations";
import { useInstanceFeatures } from "@/lib/instance-features";

// DayOfWeek names, matching the backend's java.time.DayOfWeek (see WEEKDAYS in the main settings
// page — duplicated here rather than shared, following ScheduledAnnouncementsPanel's convention of
// each panel owning its own day list).
const DAY_ORDER = [
  "MONDAY",
  "TUESDAY",
  "WEDNESDAY",
  "THURSDAY",
  "FRIDAY",
  "SATURDAY",
  "SUNDAY",
] as const;
type Day = (typeof DAY_ORDER)[number];

const DAY_LABELS: Record<Lang, Record<Day, string>> = {
  en: {
    MONDAY: "Mon",
    TUESDAY: "Tue",
    WEDNESDAY: "Wed",
    THURSDAY: "Thu",
    FRIDAY: "Fri",
    SATURDAY: "Sat",
    SUNDAY: "Sun",
  },
  es: {
    MONDAY: "Lun",
    TUESDAY: "Mar",
    WEDNESDAY: "Mié",
    THURSDAY: "Jue",
    FRIDAY: "Vie",
    SATURDAY: "Sáb",
    SUNDAY: "Dom",
  },
  va: {
    MONDAY: "Dl",
    TUESDAY: "Dt",
    WEDNESDAY: "Dc",
    THURSDAY: "Dj",
    FRIDAY: "Dv",
    SATURDAY: "Ds",
    SUNDAY: "Dg",
  },
};

interface VoiceCallSettingsApi {
  enabled: boolean;
  greetingName: string | null;
  transferNumber: string | null;
  transferDays: string[];
  transferFrom: string;
  transferTo: string;
}

// DISABLING (V124): the owner switched voice off and the platform is turning the call button off.
type VoicemailStatus = "PENDING" | "READY" | "FAILED" | "DISABLING";

interface VoicemailApi {
  voicemailStatus: VoicemailStatus | null;
  voicemailMediaId: string | null;
  voicemailScript: string | null;
  voicemailConfiguredAt: string | null;
  voicemailError: string | null;
}

interface BotWithVoiceCalls extends VoicemailApi {
  voiceCalls: VoiceCallSettingsApi | null;
}

function readVoicemail(bot: Partial<VoicemailApi>): VoicemailApi {
  return {
    voicemailStatus: bot.voicemailStatus ?? null,
    voicemailMediaId: bot.voicemailMediaId ?? null,
    voicemailScript: bot.voicemailScript ?? null,
    voicemailConfiguredAt: bot.voicemailConfiguredAt ?? null,
    voicemailError: bot.voicemailError ?? null,
  };
}

const NO_VOICEMAIL: VoicemailApi = {
  voicemailStatus: null,
  voicemailMediaId: null,
  voicemailScript: null,
  voicemailConfiguredAt: null,
  voicemailError: null,
};

// The slice of GET /api/account/billing the switch needs (spec ai-provider-keys): calls need a paid
// plan and the owner's OpenAI key, except for sponsored accounts and accounts still in their
// notice period — the two cases where the account has no cap at all.
interface VoiceBilling {
  plan: string;
  spend?: {
    capMicros: number | null;
    ownKeys?: string[];
    failingKeys?: string[];
  } | null;
}

// What stops the switch, in the order the owner has to fix it. null = nothing stops it (or billing
// could not be read; the backend refuses the call itself either way).
type VoiceBlock = "plan" | "key" | "failing" | null;

function voiceBlockFor(billing: VoiceBilling | null): VoiceBlock {
  if (!billing?.spend) return null;
  const { capMicros, ownKeys = [], failingKeys = [] } = billing.spend;
  const uncapped = capMicros == null;
  if (billing.plan === "FREE" && !uncapped) return "plan";
  if (failingKeys.includes("OPENAI")) return "failing";
  if (!ownKeys.includes("OPENAI") && !uncapped) return "key";
  return null;
}

// The Voice calls panel: owner-facing config for inbound AI phone answering (PUT
// /api/bots/{id}/voice-calls). Self-fetches its slice of the bot the same way
// ScheduledAnnouncementsPanel and IntegrationsApiPanel do, rather than threading state through the
// already-enormous settings page. Only rendered by the parent when the bot holds VOICE_CALLS —
// see the hasVoiceCalls gate in page.tsx.
export default function VoiceCallsPanel({ botId }: { botId: string }) {
  const { lang } = useLanguage();
  const t = translations[lang];
  const dayLabels = pick(DAY_LABELS, lang);

  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState<{ kind: "ok" | "err"; text: string } | null>(null);

  const [voiceBlock, setVoiceBlock] = useState<VoiceBlock>(null);
  // No LiveKit setup on this instance: calls cannot be turned on (unknown while loading counts as on).
  const voiceOff = useInstanceFeatures()?.voice === false;
  const [enabled, setEnabled] = useState(false);
  const [greetingName, setGreetingName] = useState("");
  const [transferNumber, setTransferNumber] = useState("");
  const [transferDays, setTransferDays] = useState<Set<Day>>(new Set());
  const [transferFrom, setTransferFrom] = useState("09:00");
  const [transferTo, setTransferTo] = useState("18:00");

  // Meta voicemail on this number, provisioned by the platform when calls are enabled. The
  // announcement is rendered from the saved greeting name, so Re-apply is held back while the
  // input differs from what was last saved — it would re-provision a stale script.
  const [voicemail, setVoicemail] = useState<VoicemailApi>(NO_VOICEMAIL);
  const [savedGreetingName, setSavedGreetingName] = useState("");
  const [reapplying, setReapplying] = useState(false);
  const [reapplyError, setReapplyError] = useState<string | null>(null);

  const load = useCallback(async () => {
    const res = await fetch(`/api/bots/${botId}`);
    if (res.ok) {
      const bot: BotWithVoiceCalls = await res.json();
      setVoicemail(readVoicemail(bot));
      const v = bot.voiceCalls;
      if (v) {
        setEnabled(Boolean(v.enabled));
        setGreetingName(v.greetingName ?? "");
        setSavedGreetingName(v.greetingName ?? "");
        setTransferNumber(v.transferNumber ?? "");
        setTransferDays(
          new Set((v.transferDays ?? []).filter((d): d is Day => (DAY_ORDER as readonly string[]).includes(d))),
        );
        setTransferFrom((v.transferFrom ?? "09:00").slice(0, 5));
        setTransferTo((v.transferTo ?? "18:00").slice(0, 5));
      }
    }
    setLoading(false);
  }, [botId]);

  useEffect(() => {
    load();
  }, [load]);

  useEffect(() => {
    fetch("/api/account/billing")
      .then((r) => (r.ok ? r.json() : null))
      .then((billing: VoiceBilling | null) => setVoiceBlock(voiceBlockFor(billing)))
      .catch(() => {});
  }, []);

  // While the platform is turning the line on or off, re-poll every 10s until the row settles.
  // Status-only: never touches the form state the owner may be editing. Same discipline as the
  // website-knowledge pill on the General tab.
  useEffect(() => {
    if (voicemail.voicemailStatus !== "PENDING" && voicemail.voicemailStatus !== "DISABLING") return;
    const timer = setInterval(() => {
      void (async () => {
        try {
          const res = await fetch(`/api/bots/${botId}`);
          if (res.ok) setVoicemail(readVoicemail(await res.json()));
        } catch {
          // transient — the next tick retries
        }
      })();
    }, 10_000);
    return () => clearInterval(timer);
  }, [voicemail.voicemailStatus, botId]);

  async function reapplyVoicemail() {
    setReapplying(true);
    setReapplyError(null);
    try {
      const res = await fetch(`/api/bots/${botId}/voice-calls/voicemail/reapply`, { method: "POST" });
      if (!res.ok) {
        const data = await res.json().catch(() => ({}));
        setReapplyError(data?.error || t.voicemailReapplyError);
        return;
      }
      setVoicemail(readVoicemail(await res.json()));
    } catch {
      setReapplyError(t.voicemailReapplyError);
    } finally {
      setReapplying(false);
    }
  }

  function toggleDay(day: Day) {
    setTransferDays((prev) => {
      const next = new Set(prev);
      if (next.has(day)) next.delete(day);
      else next.add(day);
      return next;
    });
  }

  async function save(e: React.FormEvent) {
    e.preventDefault();
    setSaving(true);
    setMessage(null);
    try {
      const res = await fetch(`/api/bots/${botId}/voice-calls`, {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          enabled,
          greetingName: greetingName.trim() || null,
          transferNumber: transferNumber.trim() || null,
          transferDays: DAY_ORDER.filter((d) => transferDays.has(d)),
          transferFrom,
          transferTo,
        }),
      });
      if (!res.ok) {
        const data = await res.json().catch(() => ({}));
        setMessage({ kind: "err", text: data?.error || t.voiceCallsSaveError });
        return;
      }
      // The save response carries the voicemail request it queued (PENDING) — or the untouched
      // READY row when nothing about the announcement changed.
      const saved: Partial<VoicemailApi> = await res.json().catch(() => ({}));
      setVoicemail(readVoicemail(saved));
      setSavedGreetingName(greetingName.trim());
      setMessage({ kind: "ok", text: t.voiceCallsSaved });
    } catch {
      setMessage({ kind: "err", text: t.voiceCallsSaveError });
    } finally {
      setSaving(false);
    }
  }

  const inputCls =
    "w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500";

  if (loading) {
    return (
      <div className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-6 mb-6 text-sm text-zinc-500 dark:text-zinc-400">
        {t.voiceCallsLoading}
      </div>
    );
  }

  return (
    <form
      onSubmit={save}
      className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-6 space-y-5 mb-6"
    >
      <div>
        <h2 className="font-semibold text-zinc-900 dark:text-zinc-100 mb-1">{t.voiceCallsTitle}</h2>
        <p className="text-sm text-zinc-500 dark:text-zinc-400">{t.voiceCallsDescription}</p>
      </div>

      {/* AI Act Art. 50 transparency: callers must be told plainly they're talking to an AI.
          Shown unconditionally (not just when enabled) so the owner always sees the commitment
          this feature makes on their behalf. */}
      <p className="text-xs text-zinc-600 dark:text-zinc-300 bg-zinc-50 dark:bg-zinc-800/50 border border-zinc-100 dark:border-zinc-800 rounded-lg px-3 py-2">
        {t.voiceCallsAiNotice}
      </p>

      {voiceBlock && (
        <div
          role="status"
          className="rounded-lg border border-amber-200 dark:border-amber-800 bg-amber-50 dark:bg-amber-900/20 px-3 py-2 text-sm text-amber-800 dark:text-amber-200"
        >
          <p>
            {voiceBlock === "plan"
              ? t.voiceCallsNeedsPlan
              : voiceBlock === "failing"
                ? t.voiceCallsKeyFailing
                : t.voiceCallsNeedsKey}
          </p>
          <Link
            href={voiceBlock === "plan" ? "/dashboard/billing" : "/dashboard/billing#ai-keys"}
            className="mt-1 inline-flex min-h-[44px] items-center font-medium underline underline-offset-2 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] rounded"
          >
            {voiceBlock === "plan" ? t.voiceCallsFixLinkPlan : t.voiceCallsFixLinkKey}
          </Link>
        </div>
      )}

      {voiceOff && (
        <p
          id="voice-off"
          role="status"
          className="text-sm text-amber-800 dark:text-amber-200 bg-amber-50 dark:bg-amber-900/20 border border-amber-200 dark:border-amber-800 rounded-lg px-3 py-2"
        >
          {t.featureOffVoice}
        </p>
      )}

      {/* A blocked account can still switch calls OFF, never ON. An instance with no voice setup
          offers no way to switch it ON either; a bot left on can still be switched off. */}
      <label
        className={`flex min-h-[44px] items-center gap-2 ${
          (voiceBlock || voiceOff) && !enabled ? "cursor-not-allowed opacity-60" : "cursor-pointer"
        }`}
      >
        <input
          type="checkbox"
          checked={enabled}
          disabled={(voiceBlock !== null || voiceOff) && !enabled}
          aria-describedby={voiceOff ? "voice-off" : undefined}
          onChange={(e) => setEnabled(e.target.checked)}
          className="accent-[#25D366]"
        />
        <span className="text-sm text-zinc-700 dark:text-zinc-200">{t.voiceCallsEnable}</span>
      </label>

      <div>
        <label
          htmlFor="voiceCallsGreetingName"
          className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1"
        >
          {t.voiceCallsGreetingName}
        </label>
        <input
          id="voiceCallsGreetingName"
          type="text"
          value={greetingName}
          onChange={(e) => setGreetingName(e.target.value)}
          placeholder={t.voiceCallsGreetingNamePlaceholder}
          className={inputCls}
        />
        <p className="mt-1 text-xs text-zinc-500 dark:text-zinc-400">{t.voiceCallsGreetingNameHelp}</p>
      </div>

      <div className="border-t border-zinc-100 dark:border-zinc-800 pt-4 space-y-3">
        <div>
          <h3 className="text-sm font-semibold text-zinc-900 dark:text-zinc-100">
            {t.voiceCallsTransferHeading}
          </h3>
          <p className="text-xs text-zinc-500 dark:text-zinc-400 mt-0.5">
            {t.voiceCallsTransferDescription}
          </p>
        </div>

        <div>
          <label
            htmlFor="voiceCallsTransferNumber"
            className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1"
          >
            {t.voiceCallsTransferNumber}
          </label>
          <input
            id="voiceCallsTransferNumber"
            type="tel"
            value={transferNumber}
            onChange={(e) => setTransferNumber(e.target.value)}
            placeholder={t.voiceCallsTransferNumberPlaceholder}
            className={inputCls}
          />
          <p className="mt-1 text-xs text-zinc-500 dark:text-zinc-400">
            {t.voiceCallsTransferNumberHelp}
          </p>
        </div>

        <div>
          <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">
            {t.voiceCallsTransferDays}
          </label>
          <div className="flex flex-wrap gap-2">
            {DAY_ORDER.map((day) => {
              const active = transferDays.has(day);
              return (
                <button
                  key={day}
                  type="button"
                  onClick={() => toggleDay(day)}
                  aria-pressed={active}
                  className={`px-3 py-1.5 text-sm font-medium rounded-full border transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] ${
                    active
                      ? "border-[#25D366] bg-[#25D366] text-[#052e16]"
                      : "border-zinc-200 dark:border-zinc-700 text-zinc-600 dark:text-zinc-300 hover:border-zinc-300 dark:hover:border-zinc-600"
                  }`}
                >
                  {dayLabels[day]}
                </button>
              );
            })}
          </div>
        </div>

        <div className="flex gap-3">
          <div>
            {/* One visible label describes the pair; each input still needs its own programmatic
                name for screen readers (WCAG 4.1.2), so "From"/"To" are appended via aria-label
                rather than splitting into two visible labels. */}
            <span className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">
              {t.voiceCallsTransferWindow}
            </span>
            <div className="flex items-center gap-2">
              <input
                type="time"
                aria-label={`${t.voiceCallsTransferWindow} — ${t.voiceCallsFrom}`}
                value={transferFrom}
                onChange={(e) => setTransferFrom(e.target.value)}
                className={`${inputCls} w-32`}
              />
              <span className="text-sm text-zinc-500 dark:text-zinc-400" aria-hidden="true">
                –
              </span>
              <input
                type="time"
                aria-label={`${t.voiceCallsTransferWindow} — ${t.voiceCallsTo}`}
                value={transferTo}
                onChange={(e) => setTransferTo(e.target.value)}
                className={`${inputCls} w-32`}
              />
            </div>
            <p className="mt-1 text-xs text-zinc-500 dark:text-zinc-400">
              {t.voiceCallsTransferWindowHelp}
            </p>
          </div>
        </div>
      </div>

      <div className="border-t border-zinc-100 dark:border-zinc-800 pt-4 space-y-3">
        <div>
          <h3 className="text-sm font-semibold text-zinc-900 dark:text-zinc-100">{t.voicemailTitle}</h3>
          <p className="text-xs text-zinc-500 dark:text-zinc-400 mt-0.5">{t.voicemailDescription}</p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {/* DESIGN.md status badges: 12px medium on rounded-full, semantic washes — green-100 /
              green-900-40 for live (Signal Green Text in the light room, raw green only in the
              dark room), amber for pending, red for failed. */}
          {voicemail.voicemailStatus === null && (
            <span
              role="status"
              className="inline-flex items-center rounded-full border border-zinc-200 dark:border-zinc-700 px-2.5 py-0.5 text-xs font-medium text-zinc-500 dark:text-zinc-400"
            >
              {t.voicemailNone}
            </span>
          )}
          {voicemail.voicemailStatus === "PENDING" && (
            <span
              role="status"
              className="inline-flex items-center rounded-full bg-amber-100 dark:bg-amber-900/20 px-2.5 py-0.5 text-xs font-medium text-amber-700 dark:text-amber-200"
            >
              {t.voicemailPending}
            </span>
          )}
          {voicemail.voicemailStatus === "DISABLING" && (
            <span
              role="status"
              className="inline-flex items-center rounded-full bg-amber-100 dark:bg-amber-900/20 px-2.5 py-0.5 text-xs font-medium text-amber-700 dark:text-amber-200"
            >
              {t.voicemailDisabling}
            </span>
          )}
          {voicemail.voicemailStatus === "READY" && (
            <span
              role="status"
              className="inline-flex items-center rounded-full bg-green-100 dark:bg-green-900/40 px-2.5 py-0.5 text-xs font-medium text-green-700 dark:text-[#25D366]"
            >
              {t.voicemailReady}{" "}
              {voicemail.voicemailConfiguredAt ? new Date(voicemail.voicemailConfiguredAt).toLocaleString() : ""}
            </span>
          )}
          {voicemail.voicemailStatus === "FAILED" && (
            <span
              role="status"
              className="inline-flex items-center rounded-full bg-red-100 dark:bg-red-900/30 px-2.5 py-0.5 text-xs font-medium text-red-700 dark:text-red-300"
              title={voicemail.voicemailError || ""}
            >
              {t.voicemailFailed}
              {voicemail.voicemailError ? ` · ${voicemail.voicemailError}` : ""}
            </span>
          )}
          <button
            type="button"
            onClick={reapplyVoicemail}
            disabled={
              reapplying ||
              voicemail.voicemailStatus === "PENDING" ||
              voicemail.voicemailStatus === "DISABLING" ||
              greetingName.trim() !== savedGreetingName
            }
            title={greetingName.trim() !== savedGreetingName ? t.voicemailSaveFirst : undefined}
            className="text-xs font-medium text-zinc-700 dark:text-zinc-200 border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-1 hover:border-[#25D366] disabled:opacity-50 disabled:cursor-not-allowed transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]"
          >
            {reapplying ? t.voicemailReapplying : t.voicemailReapply}
          </button>
        </div>

        {reapplyError && <p className="text-xs text-red-600 dark:text-red-400">{reapplyError}</p>}

        {voicemail.voicemailScript && (
          <div>
            <span className="block text-xs font-medium text-zinc-700 dark:text-zinc-200 mb-1">
              {t.voicemailScriptLabel}
            </span>
            <p className="text-xs text-zinc-600 dark:text-zinc-300 bg-zinc-50 dark:bg-zinc-800/50 border border-zinc-100 dark:border-zinc-800 rounded-lg px-3 py-2">
              {voicemail.voicemailScript}
            </p>
          </div>
        )}
      </div>

      {message && (
        <p
          className={`text-sm ${
            message.kind === "ok" ? "text-green-700 dark:text-[#25D366]" : "text-red-600 dark:text-red-400"
          }`}
        >
          {message.text}
        </p>
      )}

      <button
        type="submit"
        disabled={saving}
        className="bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors disabled:opacity-50"
      >
        {saving ? t.voiceCallsSaving : t.voiceCallsSave}
      </button>
    </form>
  );
}
