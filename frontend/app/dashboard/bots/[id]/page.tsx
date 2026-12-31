"use client";

import { useEffect, useState, useCallback, use } from "react";
import Link from "next/link";
import { useIsOperator } from "@/lib/operator-context";
import { useLanguage } from "@/lib/language-context";
import { translations } from "@/lib/translations";
import { IS_HR } from "@/lib/flavor";
import BotAvatar from "@/components/BotAvatar";
import { lookOf } from "@/lib/assistant-pets";
import ChannelChips from "@/components/ChannelChips";
import ConnectPreflightModal from "./ConnectPreflightModal";
import { useInstanceFeatures } from "@/lib/instance-features";
import AssistantPanel from "./AssistantPanel";
import { ChannelConnectProvider, ChannelLines, type ChannelLine } from "./channel-connect";
import { useWhatsappConnect } from "./useWhatsappConnect";
import { useInstagramConnect } from "./useInstagramConnect";
import { googleReturnNotice, useGoogleConnect, useGoogleReturnFlag } from "./useGoogleConnect";
import { usePetDrag, type DropTarget } from "./usePetDrag";
import MoveToPhone, { useMoveToPhone } from "./MoveToPhone";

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
  ownerUnread?: number;
  ownerThreadStarted?: boolean;
  replyMode?: string;
  whatsappNumber: string | null;
  businessPhone?: string | null;
  coexistence?: boolean;
  capabilities?: string[];
  instagramConnected?: boolean;
  instagramUsername?: string | null;
  instagramTokenExpiresAt?: string | null;
  googleCalendarConnected?: boolean;
  gmailConnected?: boolean;
  /** Where email goes out from: the owner's Gmail, their own mailbox (which wins), or nowhere. */
  emailSender?: "GMAIL" | "MAILBOX" | null;
  emailSenderAddress?: string | null;
  _count: { conversations: number };
  integrations: Array<{ type: string; enabled: boolean }>;
}

// Host-relative would resolve against the dashboard host (app.expressai.bot), which
// middleware.ts rewrites onto /dashboard/*, 404ing this guide. Same convention as
// app/sitemap.ts, app/robots.ts and the guide page itself: pin to the public site host.
const SITE = process.env.NEXT_PUBLIC_SITE_URL ?? "https://www.expressai.bot";

export default function BotDetailPage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = use(params);
  const [bot, setBot] = useState<Bot | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const { lang } = useLanguage();
  const t = translations[lang];

  const [disconnecting, setDisconnecting] = useState(false);
  const [disconnectError, setDisconnectError] = useState<string | null>(null);
  // Operator-only "attach a number already in a WABA we operate" (no signup popup).
  const isOperator = useIsOperator();
  const [attachWabaId, setAttachWabaId] = useState("");
  const [attachPhoneId, setAttachPhoneId] = useState("");
  const [attaching, setAttaching] = useState(false);
  const [attachError, setAttachError] = useState<string | null>(null);
  const [igDisconnecting, setIgDisconnecting] = useState(false);
  const fetchBot = useCallback(async () => {
    const res = await fetch(`/api/bots/${id}`);
    if (res.ok) {
      setBot(await res.json());
      setError(null);
    } else if (res.status === 401) {
      setError(t.sessionExpired);
    } else {
      setError(t.botNotFound);
    }
    setLoading(false);
  }, [id, t.sessionExpired, t.botNotFound]);

  useEffect(() => {
    fetchBot();
  }, [fetchBot]);

  const isConnected = bot?.status === "CONNECTED";
  const whatsapp = useWhatsappConnect({ botId: id, loading, isConnected, onConnected: fetchBot });
  const instagram = useInstagramConnect(id);
  const { setNotice: setIgNotice } = instagram;
  const google = useGoogleConnect(id, "ASSISTANT");
  const googleReturn = useGoogleReturnFlag();
  // Controls for a provider this instance has no credentials for are shown off, with the reason.
  // Unknown (still loading, or unreadable) counts as on: only an explicit false disables.
  const features = useInstanceFeatures();
  const whatsappOff = features?.whatsapp === false;
  const instagramOff = features?.instagram === false;
  const googleOff = features?.google === false;
  const phone = useMoveToPhone();
  const pet = usePetDrag((target) => {
    if (target === "PHONE") phone.link.requestCode();
    else if (target === "WHATSAPP") whatsapp.start();
    else if (target === "INSTAGRAM") instagram.start();
    else google.start();
  });

  // The admin assistant's WhatsApp link (?connect=whatsapp) lands on the connection step itself.
  const [guided, setGuided] = useState(false);
  const connectReady = !!bot && !isConnected && !whatsapp.disabled && !whatsappOff;
  const startWhatsapp = whatsapp.start;
  useEffect(() => {
    if (loading) return;
    const params = new URLSearchParams(window.location.search);
    if (params.get("connect") !== "whatsapp") return;
    params.delete("connect");
    const query = params.toString();
    window.history.replaceState(null, "", window.location.pathname + (query ? `?${query}` : ""));
    // The flag goes either way, or it would open the dialog after a later disconnect.
    if (!connectReady) return;
    setGuided(true);
    startWhatsapp();
  }, [loading, connectReady, startWhatsapp]);

  // Surface the ?instagram= flag the OAuth callback route bounces back with, then strip it from
  // the URL so a refresh doesn't replay the toast.
  useEffect(() => {
    const params = new URLSearchParams(window.location.search);
    const flag = params.get("instagram");
    if (!flag) return;
    if (flag === "connected") {
      setIgNotice({ kind: "success", text: t.instagramConnectedToast });
    } else if (flag === "in-use") {
      setIgNotice({ kind: "error", text: t.instagramAccountInUse });
    } else if (flag === "cancelled") {
      setIgNotice({ kind: "error", text: t.instagramConnectCancelled });
    } else {
      setIgNotice({ kind: "error", text: t.instagramConnectError });
    }
    params.delete("instagram");
    const query = params.toString();
    window.history.replaceState(null, "", window.location.pathname + (query ? `?${query}` : ""));
    // Run once on mount; the flag only exists right after the OAuth bounce.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  async function handleInstagramDisconnect() {
    if (!window.confirm(t.instagramDisconnectConfirm)) return;
    setIgDisconnecting(true);
    setIgNotice(null);
    try {
      const res = await fetch("/api/instagram/disconnect", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ botId: id }),
      });
      if (!res.ok) {
        setIgNotice({ kind: "error", text: t.disconnectFailed });
        return;
      }
      await fetchBot();
    } catch {
      setIgNotice({ kind: "error", text: t.disconnectFailed });
    } finally {
      setIgDisconnecting(false);
    }
  }

  async function handleAttachExisting(e: React.FormEvent) {
    e.preventDefault();
    setAttaching(true);
    setAttachError(null);
    try {
      const res = await fetch("/api/whatsapp/attach-existing", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          botId: id,
          wabaId: attachWabaId.trim(),
          phoneNumberId: attachPhoneId.trim(),
        }),
      });
      if (!res.ok) {
        // The backend's message is the useful part: Meta's refusal, the wrong-WABA pair, or the
        // bot the number is already on.
        let message: string | undefined;
        try {
          message = (await res.json())?.message;
        } catch {
          // non-JSON error body
        }
        setAttachError(message ? `${t.attachExistingFailed} ${message}` : t.attachExistingFailed);
        return;
      }
      setAttachWabaId("");
      setAttachPhoneId("");
      await fetchBot();
    } catch {
      setAttachError(t.attachExistingFailed);
    } finally {
      setAttaching(false);
    }
  }

  async function handleDisconnect() {
    if (!window.confirm(t.disconnectConfirm)) return;
    setDisconnecting(true);
    setDisconnectError(null);
    try {
      const res = await fetch("/api/whatsapp/coexistence/disconnect", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ botId: id }),
      });
      if (!res.ok) {
        setDisconnectError(t.disconnectFailed);
        return;
      }
      await fetchBot();
    } catch {
      setDisconnectError(t.disconnectFailed);
    } finally {
      setDisconnecting(false);
    }
  }

  if (loading) return <p className="text-zinc-500 dark:text-zinc-400">{t.loading}</p>;
  if (!bot) return <p className="text-red-500">{error || t.botNotFound}</p>;

  const hasInstagram = bot.capabilities?.includes("INSTAGRAM") ?? false;
  const hasInstagramLab = bot.capabilities?.includes("INSTAGRAM_LAB") ?? false;
  const igTokenExpiringSoon =
    !!bot.instagramTokenExpiresAt &&
    new Date(bot.instagramTokenExpiresAt).getTime() - Date.now() < 7 * 24 * 60 * 60 * 1000;

  // Google brings Calendar and email together; it is complete once Calendar is on and email goes
  // out one way or another (Gmail, or the owner's own mailbox, which keeps sending).
  const calendarOn = !!bot.googleCalendarConnected;
  const emailSender = bot.emailSender ?? null;
  const googleComplete = calendarOn && emailSender !== null;
  const googleLines: ChannelLine[] = [
    {
      label: t.googleLineCalendar,
      text: calendarOn ? t.googleStateConnected : t.googleStateNotConnected,
      done: calendarOn,
    },
    {
      label: t.googleLineEmail,
      text:
        emailSender === "GMAIL"
          ? t.googleEmailViaGmail
          : emailSender === "MAILBOX"
            ? bot.emailSenderAddress
              ? `${t.googleEmailViaMailbox} ${bot.emailSenderAddress}`
              : t.googleEmailViaMailboxUnnamed
            : t.googleStateNotConnected,
      done: emailSender !== null,
    },
  ];

  const dropsOnWhatsapp = !isConnected && !whatsapp.disabled && !whatsappOff;
  const dropsOnInstagram = hasInstagram && !bot.instagramConnected && !instagramOff;
  const dropsOnGoogle = !googleComplete && !googleOff;
  const canDrag = phone.accepts || dropsOnWhatsapp || dropsOnInstagram || dropsOnGoogle;
  // Signal Green, never the pet's colour (DESIGN.md).
  const dropRing = (channel: DropTarget, accepts: boolean) =>
    !pet.drag || !accepts
      ? ""
      : pet.drag.over === channel
        ? "ring-2 ring-[#25D366] bg-green-50 dark:bg-[#25D366]/10"
        : "ring-1 ring-[#25D366]/60";

  return (
    <div>
      <div className="flex flex-wrap items-center gap-x-4 gap-y-3 mb-6">
        <span
          onPointerDown={canDrag ? pet.onPointerDown : undefined}
          onDragStart={(e) => e.preventDefault()}
          onContextMenu={canDrag ? (e) => e.preventDefault() : undefined}
          className={canDrag ? "inline-flex touch-none select-none cursor-grab [-webkit-touch-callout:none]" : "inline-flex"}
        >
          <BotAvatar name={bot.name} avatarUrl={bot.avatarUrl} pet={lookOf(bot)} className="w-16 h-16" live />
        </span>
        <div className="min-w-0">
          <h1 className="text-2xl font-bold break-words">{bot.name}</h1>
          <ChannelChips whatsapp={isConnected} instagram={!!bot.instagramConnected} className="mt-1" />
        </div>
        <div className="flex flex-wrap gap-2 sm:ml-auto">
          <Link
            href={`/bots/${id}/settings`}
            className="text-sm border border-zinc-200 dark:border-zinc-700 px-4 py-2 rounded-lg hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors"
          >
            {t.settings}
          </Link>
          <Link
            href={`/bots/${id}/conversations`}
            className="text-sm border border-zinc-200 dark:border-zinc-700 px-4 py-2 rounded-lg hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors"
          >
            {t.conversationsCount} ({bot._count.conversations})
          </Link>
          {/* Announcements go out over WhatsApp only (spec assistant-workspace). */}
          {bot.whatsappNumber && (
            <Link
              href={`/bots/${id}/announcements`}
              className="text-sm border border-zinc-200 dark:border-zinc-700 px-4 py-2 rounded-lg hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors"
            >
              {t.announcementReportsTitle}
            </Link>
          )}
          {/* Gated on both halves: the capability, and an account actually connected — the Lab
              can neither publish nor draw its grid preview without one. */}
          {hasInstagramLab && bot.instagramConnected && (
            <Link
              href={`/bots/${id}/instagram-lab`}
              className="text-sm border border-zinc-200 dark:border-zinc-700 px-4 py-2 rounded-lg hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors"
            >
              {t.instagramLab}
            </Link>
          )}
        </div>
      </div>

      {googleReturn && (
        <p
          role="status"
          className="mb-4 rounded-xl border border-zinc-200 dark:border-zinc-700 bg-zinc-50 dark:bg-zinc-800/50 px-4 py-3 text-sm text-zinc-800 dark:text-zinc-100"
        >
          {googleReturnNotice(t, googleReturn, {
            calendar: calendarOn,
            gmail: !!bot.gmailConnected,
            mailbox: emailSender === "MAILBOX",
          })}
        </p>
      )}

      <MoveToPhone
        phone={phone}
        name={bot.name}
        avatarUrl={bot.avatarUrl}
        look={lookOf(bot)}
        onPointerDown={pet.onPointerDown}
        dragging={!!pet.drag}
        dropRing={dropRing("PHONE", phone.accepts)}
      />

      {/* The assistant comes first: the owner can talk to it before connecting anything. */}
      <ChannelConnectProvider
        channels={{
          GOOGLE: {
            connected: googleComplete,
            lines: googleLines,
            unavailable: googleOff ? t.featureOffGoogle : null,
            connecting: google.connecting,
            error: null,
            start: google.start,
          },
          WHATSAPP: {
            connected: isConnected,
            unavailable: whatsappOff
              ? t.featureOffWhatsapp
              : whatsapp.disabled
                ? t.coexistenceDisabledHint
                : null,
            connecting: whatsapp.connecting,
            error: whatsapp.error,
            start: whatsapp.start,
          },
          INSTAGRAM: {
            connected: !!bot.instagramConnected,
            unavailable: instagramOff ? t.featureOffInstagram : null,
            connecting: instagram.connecting,
            error: instagram.notice?.kind === "error" ? instagram.notice.text : null,
            start: instagram.start,
          },
        }}
      >
        <AssistantPanel
          ownerUnread={bot.ownerUnread}
          botId={id}
          startOnOwner={!isConnected && !bot.instagramConnected && !bot.ownerThreadStarted}
          botName={bot.name}
          avatarUrl={bot.avatarUrl}
          pet={lookOf(bot)}
        />
      </ChannelConnectProvider>

      <section aria-labelledby="channels-title" className="mt-10">
        <h2 id="channels-title" className="text-lg font-semibold">{t.channelsTitle}</h2>
        <p className="text-sm text-zinc-500 dark:text-zinc-400 mt-1 mb-4">{t.channelsIntro}</p>
      <div className="grid md:grid-cols-2 gap-6">
        {/* WhatsApp Connection (Coexistence): the main channel */}
        <div
          data-drop-channel={dropsOnWhatsapp ? "WHATSAPP" : undefined}
          className={`bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-6 ${dropRing("WHATSAPP", dropsOnWhatsapp)}`}
        >
          <div className="flex items-center justify-between gap-3 mb-4">
            <h3 className="font-semibold">{t.whatsappConnection}</h3>
            <span className="text-xs font-medium text-zinc-500 dark:text-zinc-400 border border-zinc-200 dark:border-zinc-700 rounded-full px-2 py-0.5">
              {t.mainChannel}
            </span>
          </div>
          {bot.replyMode === "WHITELIST" && (
            <div className="mb-4 bg-amber-50 dark:bg-amber-900/20 border border-amber-200 dark:border-amber-800 text-amber-800 dark:text-amber-200 text-xs px-3 py-2.5 rounded-lg">
              <p className="font-semibold">{t.newBotReplyHintTitle}</p>
              <p className="mt-1">{t.newBotReplyHintBody}</p>
            </div>
          )}
          {isConnected ? (
            <div className="text-center py-4">
              <div className="w-16 h-16 mx-auto rounded-full bg-green-100 dark:bg-green-900/40 flex items-center justify-center mb-3">
                <svg className="w-8 h-8 text-green-600 dark:text-green-400" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M5 13l4 4L19 7" /></svg>
              </div>
              <p className="text-sm font-medium text-zinc-700 dark:text-zinc-200">{t.whatsappConnected}</p>
              {bot.whatsappNumber && (
                <p className="text-xs text-zinc-400 dark:text-zinc-500 mt-1">{bot.whatsappNumber}</p>
              )}
              <button
                onClick={handleDisconnect}
                disabled={disconnecting}
                className="mt-4 text-sm text-red-600 dark:text-red-400 border border-red-200 dark:border-red-900 px-4 py-2 rounded-lg hover:bg-red-50 dark:hover:bg-red-900/30 transition-colors disabled:opacity-50"
              >
                {disconnecting ? t.disconnecting : t.disconnectWhatsapp}
              </button>
              {disconnectError && (
                <p className="text-xs text-red-600 dark:text-red-400 mt-3">{disconnectError}</p>
              )}
            </div>
          ) : (
            <div>
              <p className="text-sm font-medium text-zinc-700 dark:text-zinc-200">{t.coexistenceCardTitle}</p>
              <p className="text-xs text-zinc-500 dark:text-zinc-400 mt-1 mb-4">{t.coexistenceCardDescription}</p>

              <div className="rounded-lg bg-zinc-50 dark:bg-zinc-800/50 border border-zinc-100 dark:border-zinc-800 p-3 mb-4">
                <p className="text-xs font-semibold uppercase tracking-wide text-zinc-500 dark:text-zinc-400 mb-2">
                  {t.coexistenceEligibilityTitle}
                </p>
                <ul className="space-y-1.5 text-xs text-zinc-600 dark:text-zinc-300 list-disc list-inside">
                  <li>{t.coexistenceHintActiveApp}</li>
                  <li>{t.coexistenceHintKeepOpen}</li>
                  <li>{t.coexistenceHintNoBlueBadge}</li>
                  <li>{t.coexistenceHintCompanionDevices}</li>
                </ul>
              </div>

              {whatsappOff || whatsapp.disabled ? (
                <p className="text-xs text-amber-700 dark:text-amber-200 bg-amber-50 dark:bg-amber-900/20 border border-amber-100 dark:border-amber-800 rounded-lg px-3 py-2">
                  {whatsappOff ? t.featureOffWhatsapp : t.coexistenceDisabledHint}
                </p>
              ) : (
                // Deliberately not disabled on !sdkReady: it opens the preflight modal regardless;
                // the readiness check (and its diagnostic report) only runs after that gate, in launchSignup.
                <button
                  onClick={whatsapp.start}
                  disabled={whatsapp.connecting}
                  className="w-full bg-[#25D366] text-[#052e16] text-sm font-medium px-5 py-2.5 rounded-lg hover:bg-[#1ebe5d] transition-colors disabled:opacity-50"
                >
                  {whatsapp.connecting ? t.coexistenceConnecting : t.coexistenceConnectButton}
                </button>
              )}

              {whatsapp.error && (
                <div className="mt-3">
                  <p className="text-xs text-red-600 dark:text-red-400">{whatsapp.error}</p>
                  <a
                    href={`${SITE}/help/connect-whatsapp${whatsapp.helpAnchor ?? ""}`}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="mt-1 inline-block text-xs text-green-700 dark:text-[#25D366] hover:underline"
                  >
                    {t.coexistenceHelpLink} →
                  </a>
                </div>
              )}

              {isOperator && (
                <details className="mt-4 border-t border-zinc-100 dark:border-zinc-800 pt-3">
                  <summary className="text-xs font-medium text-zinc-600 dark:text-zinc-300 cursor-pointer">
                    {t.attachExistingTitle}
                  </summary>
                  <form onSubmit={handleAttachExisting} className="mt-3 space-y-2">
                    <p className="text-xs text-zinc-500 dark:text-zinc-400">{t.attachExistingHint}</p>
                    <label className="block text-xs text-zinc-600 dark:text-zinc-300">
                      {t.attachExistingWabaId}
                      <input
                        value={attachWabaId}
                        onChange={(e) => setAttachWabaId(e.target.value)}
                        inputMode="numeric"
                        required
                        className="mt-1 w-full rounded-lg border border-zinc-200 dark:border-zinc-700 bg-white dark:bg-zinc-900 px-3 py-2 text-sm"
                      />
                    </label>
                    <label className="block text-xs text-zinc-600 dark:text-zinc-300">
                      {t.attachExistingPhoneNumberId}
                      <input
                        value={attachPhoneId}
                        onChange={(e) => setAttachPhoneId(e.target.value)}
                        inputMode="numeric"
                        required
                        className="mt-1 w-full rounded-lg border border-zinc-200 dark:border-zinc-700 bg-white dark:bg-zinc-900 px-3 py-2 text-sm"
                      />
                    </label>
                    <button
                      type="submit"
                      disabled={attaching}
                      className="w-full text-sm border border-zinc-200 dark:border-zinc-700 px-4 py-2 rounded-lg hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors disabled:opacity-50"
                    >
                      {attaching ? t.attachExistingAttaching : t.attachExistingButton}
                    </button>
                    {attachError && (
                      <p className="text-xs text-red-600 dark:text-red-400">{attachError}</p>
                    )}
                  </form>
                </details>
              )}
            </div>
          )}
        </div>

        {/* Instagram Connection (Business Login) — only for bots provisioned with the capability */}
        {hasInstagram && (
          <div
            data-drop-channel={dropsOnInstagram ? "INSTAGRAM" : undefined}
            className={`bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-6 ${dropRing("INSTAGRAM", dropsOnInstagram)}`}
          >
            <h3 className="font-semibold mb-4">{t.instagramConnection}</h3>
            {bot.instagramConnected ? (
              <div className="text-center py-4">
                <div className="w-16 h-16 mx-auto rounded-full bg-fuchsia-100 dark:bg-fuchsia-900/40 flex items-center justify-center mb-3">
                  <svg className="w-8 h-8 text-fuchsia-600 dark:text-fuchsia-400" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M5 13l4 4L19 7" /></svg>
                </div>
                <p className="text-sm font-medium text-zinc-700 dark:text-zinc-200">{t.instagramConnected}</p>
                {bot.instagramUsername && (
                  <p className="text-xs text-zinc-400 dark:text-zinc-500 mt-1">@{bot.instagramUsername}</p>
                )}
                {igTokenExpiringSoon && (
                  <p className="text-xs text-amber-700 dark:text-amber-200 bg-amber-50 dark:bg-amber-900/20 border border-amber-100 dark:border-amber-800 rounded-lg px-3 py-2 mt-3">
                    {t.instagramTokenExpiring}
                  </p>
                )}
                <button
                  onClick={handleInstagramDisconnect}
                  disabled={igDisconnecting}
                  className="mt-4 text-sm text-red-600 dark:text-red-400 border border-red-200 dark:border-red-900 px-4 py-2 rounded-lg hover:bg-red-50 dark:hover:bg-red-900/30 transition-colors disabled:opacity-50"
                >
                  {igDisconnecting ? t.disconnecting : t.instagramDisconnect}
                </button>
              </div>
            ) : (
              <div>
                <p className="text-sm font-medium text-zinc-700 dark:text-zinc-200">{t.instagramCardTitle}</p>
                <p className="text-xs text-zinc-500 dark:text-zinc-400 mt-1 mb-4">{t.instagramCardDescription}</p>
                <button
                  onClick={instagram.start}
                  disabled={instagram.connecting || instagramOff}
                  aria-describedby={instagramOff ? "instagram-off" : undefined}
                  className="w-full bg-fuchsia-600 text-white text-sm font-medium px-5 py-2.5 rounded-lg hover:bg-fuchsia-700 transition-colors disabled:opacity-50"
                >
                  {instagram.connecting ? t.instagramConnecting : t.instagramConnectButton}
                </button>
                {instagramOff && (
                  <p id="instagram-off" className="mt-2 text-xs text-zinc-500 dark:text-zinc-400">
                    {t.featureOffInstagram}
                  </p>
                )}
              </div>
            )}
            {instagram.notice && (
              <p
                className={`text-xs mt-3 ${
                  instagram.notice.kind === "success"
                    ? "text-green-600 dark:text-green-400"
                    : "text-red-600 dark:text-red-400"
                }`}
              >
                {instagram.notice.text}
              </p>
            )}
          </div>
        )}
      </div>
      </section>

      {/* What I can do: tools the assistant uses for the owner, not channels customers write on. */}
      <section aria-labelledby="tools-title" className="mt-10">
        <h2 id="tools-title" className="text-lg font-semibold">{t.whatICanDoTitle}</h2>
        <p className="text-sm text-zinc-500 dark:text-zinc-400 mt-1 mb-4">{t.whatICanDoIntro}</p>
        <div className="grid md:grid-cols-2 gap-6">
          <div
            data-drop-channel={dropsOnGoogle ? "GOOGLE" : undefined}
            className={`bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-6 ${dropRing("GOOGLE", dropsOnGoogle)}`}
          >
            <h3 className="font-semibold">{t.googleCardTitle}</h3>
            <p className="text-xs text-zinc-500 dark:text-zinc-400 mt-1">{t.googleCardDescription}</p>
            <ChannelLines lines={googleLines} />
            {!googleComplete && (
              <button
                type="button"
                onClick={google.start}
                disabled={google.connecting || googleOff}
                aria-describedby={googleOff ? "google-off" : undefined}
                className="mt-4 w-full bg-[#25D366] text-[#052e16] text-sm font-semibold px-5 py-2.5 rounded-lg hover:bg-[#1ebe5d] transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 dark:focus-visible:ring-offset-zinc-900 disabled:opacity-50"
              >
                {google.connecting ? t.googleConnecting : t.googleConnectButton}
              </button>
            )}
            {!googleComplete && googleOff && (
              <p id="google-off" className="mt-2 text-xs text-zinc-500 dark:text-zinc-400">
                {t.featureOffGoogle}
              </p>
            )}
          </div>
        </div>
      </section>

      <div className="grid md:grid-cols-2 gap-6 mt-10">
        {/* Personality — hidden in the HR flavor, where the prompt is platform-fixed */}
        {!IS_HR && (
        <div className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-6 md:col-span-2">
          <h2 className="font-semibold mb-2">{t.personality}</h2>
          <p className="text-sm text-zinc-600 dark:text-zinc-300 whitespace-pre-wrap">{bot.personality}</p>
        </div>
        )}
      </div>

      {pet.drag && (
        <div
          aria-hidden="true"
          className="pointer-events-none fixed z-50 -translate-x-1/2 -translate-y-1/2"
          style={{ left: pet.drag.x, top: pet.drag.y }}
        >
          <BotAvatar name={bot.name} avatarUrl={bot.avatarUrl} pet={lookOf(bot)} className="w-16 h-16" />
        </div>
      )}

      {whatsapp.preflightOpen && (
        <ConnectPreflightModal number={guided ? bot.businessPhone : null} onCancel={whatsapp.cancelPreflight} onConfirm={whatsapp.confirmPreflight} />
      )}
    </div>
  );
}
