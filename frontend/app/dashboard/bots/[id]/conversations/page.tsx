"use client";

import { useEffect, useState, useCallback, use, useRef, useLayoutEffect, type FormEvent, type KeyboardEvent } from "react";
import Link from "next/link";
import ChatText from "@/components/ChatText";
import { useLanguage } from "@/lib/language-context";
import { translations } from "@/lib/translations";
import AnnouncementComposer from "./AnnouncementComposer";
import type { ConversationMessage, ConversationRow, CustomerMemoryFact, DeliveryStatus } from "@/lib/conversation-row";

const DISPLAY_PHONE_MAX = 10;

// How many messages to load per page. The full history stays in the database; the thread view only
// ever holds a recent window plus whatever the operator pages in via "Load earlier".
const MESSAGE_PAGE_SIZE = 30;

type Message = ConversationMessage;
type Conversation = ConversationRow;

// Media bubbles store "[Imagen]" / "[Document] report.pdf"-style markers as their content. Once
// the real preview/download renders, repeating the marker underneath is noise.
function isMediaPlaceholder(msg: Message): boolean {
  if (msg.mediaType === "IMAGE") return /^\[(Image|Imagen)\]$/.test(msg.content);
  return msg.mediaType === "DOCUMENT" && !!msg.mediaAvailable && /^\[(Document|Documento)\]/.test(msg.content);
}

function ConversationImage({ src, filename }: { src: string | null; filename?: string | null }) {
  const { lang } = useLanguage();
  const t = translations[lang];
  const [failed, setFailed] = useState(false);

  // An archive key doesn't guarantee the file is still readable. Only retry stored images.
  if (!src || failed) {
    return (
      <div className="mb-1 flex flex-wrap items-center gap-x-2 text-sm">
        <span role="status">{t.imageUnavailable}</span>
        {src && (
          <button
            type="button"
            className="py-1 font-medium underline underline-offset-2 hover:no-underline focus-visible:ring-2 focus-visible:ring-[#25D366]"
            onClick={() => setFailed(false)}
          >
            {t.retry}
          </button>
        )}
      </div>
    );
  }

  return (
    <a href={src} target="_blank" rel="noreferrer">
      {/* eslint-disable-next-line @next/next/no-img-element */}
      <img
        src={src}
        alt={filename || t.imageAlt}
        loading="lazy"
        onError={() => setFailed(true)}
        className="rounded-lg max-h-64 max-w-full mb-1"
      />
    </a>
  );
}

function isInstagram(conv: Conversation): boolean {
  return conv.channel === "INSTAGRAM";
}

/** A website visitor from the web chat relay: no phone number, answered by a person. */
function isWeb(conv: Conversation): boolean {
  return conv.channel === "WEB";
}

/** Instagram and web threads have none of the WhatsApp-only affordances. */
function isWhatsapp(conv: Conversation): boolean {
  return !isInstagram(conv) && !isWeb(conv);
}

/** The channel's raw identity: the IG handle (or IGSID) for Instagram, the phone digits for WhatsApp. */
function rawContactId(conv: Conversation): string {
  if (isInstagram(conv)) {
    return conv.externalUsername ? `@${conv.externalUsername}` : conv.whatsappJid.split("@")[0];
  }
  if (isWeb(conv)) {
    return "Web";
  }
  return conv.whatsappJid.split("@")[0];
}

function conversationLabel(conv: Conversation): string {
  if (conv.displayPhone && conv.displayPhone.trim().length > 0) {
    return conv.displayPhone;
  }
  if (conv.contactName && conv.contactName.trim().length > 0) {
    return conv.contactName;
  }
  return rawContactId(conv);
}

// Avoids re-rendering the message list (and losing scroll/selection state) when the
// poll returns no new messages and no status changed. Compares ids, statuses and
// length only — content is immutable so referential change is enough.
function sameStatuses(a: Message[], b: Message[]): boolean {
  if (a.length !== b.length) return false;
  for (let i = 0; i < a.length; i++) {
    if (a[i].id !== b[i].id) return false;
    if ((a[i].deliveryStatus ?? "SENT") !== (b[i].deliveryStatus ?? "SENT")) return false;
  }
  return true;
}

// Merge a freshly-fetched page into the messages already on screen, de-duplicating by id so paged
// history and polled updates never produce duplicates. Incoming copies win (they carry the latest
// delivery status), and the result is kept in chronological order.
function mergeMessages(prev: Message[], incoming: Message[]): Message[] {
  if (incoming.length === 0) return prev;
  const byId = new Map<string, Message>();
  for (const m of prev) byId.set(m.id, m);
  for (const m of incoming) byId.set(m.id, { ...byId.get(m.id), ...m });
  return Array.from(byId.values()).sort((a, b) => a.createdAt.localeCompare(b.createdAt));
}

// WhatsApp-style delivery indicator. Single check = sent to the WhatsApp server,
// double check = delivered to the recipient's phone, double blue = read.
// FAILED renders a red warning. We only render for outbound (non-USER) messages.
function DeliveryTicks({ status }: { status: DeliveryStatus | undefined }) {
  const { lang } = useLanguage();
  const t = translations[lang];
  if (status === "FAILED") {
    return (
      <span className="inline-flex items-center text-red-600 dark:text-red-400" aria-label={t.deliveryFailed} title={t.deliveryFailed}>
        <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round">
          <circle cx="12" cy="12" r="10" />
          <line x1="12" y1="8" x2="12" y2="12" />
          <line x1="12" y1="16" x2="12.01" y2="16" />
        </svg>
      </span>
    );
  }

  const effective = status ?? "SENT";
  const isDouble = effective === "DELIVERED" || effective === "READ";
  const color = effective === "READ" ? "text-[#34B7F1]" : "text-zinc-500 dark:text-zinc-400";
  const label =
    effective === "READ" ? t.deliveryRead : effective === "DELIVERED" ? t.deliveryDelivered : t.deliverySent;

  return (
    <span className={`inline-flex items-center ${color}`} aria-label={label} title={label}>
      <svg width="14" height="14" viewBox="0 0 18 18" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
        {isDouble && <polyline points="1.5,10 5,13.5 11,7.5" />}
        <polyline points={isDouble ? "6.5,10 10,13.5 16.5,4.5" : "3,10 7,14 15,5"} />
      </svg>
    </span>
  );
}

export default function ConversationsPage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = use(params);
  // null = first fetch still in flight, so the empty state never flashes before data lands.
  const [conversations, setConversations] = useState<Conversation[] | null>(null);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [messages, setMessages] = useState<Message[]>([]);
  const [threadLoading, setThreadLoading] = useState(false);
  const [threadError, setThreadError] = useState(false);
  const [hasMoreMessages, setHasMoreMessages] = useState(false);
  const [loadingEarlier, setLoadingEarlier] = useState(false);
  // The scrollable message container, plus a one-shot instruction applied right after the next
  // render: jump to the latest message, or hold the viewport in place when prepending history.
  const messagesRef = useRef<HTMLDivElement>(null);
  const pendingScroll = useRef<{ type: "bottom" | "preserve"; prevHeight?: number } | null>(null);
  const [reply, setReply] = useState("");
  const [attachment, setAttachment] = useState<File | null>(null);
  const attachmentInputRef = useRef<HTMLInputElement>(null);
  const [sending, setSending] = useState(false);
  const [sendError, setSendError] = useState("");
  const [togglingPause, setTogglingPause] = useState(false);
  const [togglingOptOut, setTogglingOptOut] = useState(false);
  const [markingDelivered, setMarkingDelivered] = useState(false);
  const [resettingContext, setResettingContext] = useState(false);
  const [memoryOpen, setMemoryOpen] = useState(false);
  const [memoryDraft, setMemoryDraft] = useState<{ key: string; value: string }[]>([]);
  const [savingMemory, setSavingMemory] = useState(false);
  const [memoryError, setMemoryError] = useState<string | null>(null);
  const [clearing, setClearing] = useState(false);
  const [editingPhoneId, setEditingPhoneId] = useState<string | null>(null);
  const [phoneDraft, setPhoneDraft] = useState("");
  const [savingPhoneId, setSavingPhoneId] = useState<string | null>(null);
  const [phoneError, setPhoneError] = useState<{ id: string; message: string } | null>(null);
  const [editingReferralCode, setEditingReferralCode] = useState(false);
  const [referralCodeDraft, setReferralCodeDraft] = useState("");
  const [savingReferralCode, setSavingReferralCode] = useState(false);
  const [referralCodeError, setReferralCodeError] = useState<string | null>(null);
  const [botWhatsappNumber, setBotWhatsappNumber] = useState<string | null>(null);
  const [copiedReferralLink, setCopiedReferralLink] = useState(false);
  const [sendingKit, setSendingKit] = useState(false);
  const [kitFeedback, setKitFeedback] = useState<{ kind: "ok" | "err"; text: string } | null>(null);
  const [removingId, setRemovingId] = useState<string | null>(null);
  const { lang } = useLanguage();
  const t = translations[lang];
  // Per-browser "read" marks: conversationId -> ISO of the latest message the operator has seen.
  // A conversation is unread when the customer's last message is newer than this.
  const [readMap, setReadMap] = useState<Record<string, string>>({});
  const readStorageKey = `convRead:${id}`;
  const [showComposer, setShowComposer] = useState(false);
  const [broadcastMsg, setBroadcastMsg] = useState<{ kind: "ok" | "err"; text: string } | null>(null);

  // Called by the composer after a send: surface the sent/total result and refresh the list so the
  // marker messages show up in each recipient's thread.
  async function handleAnnouncementSent(sent: number, total: number) {
    setBroadcastMsg({
      kind: "ok",
      text: t.announcementResult.replace("{sent}", String(sent)).replace("{total}", String(total)),
    });
    try {
      const r = await fetch(`/api/bots/${id}/conversations`);
      const cs = await r.json();
      if (Array.isArray(cs)) setConversations(cs);
    } catch {
      // list refresh is best-effort
    }
  }

  const convList = conversations ?? [];
  const selectedConversation = convList.find((conv) => conv.id === selectedId) ?? null;
  const isPaused = Boolean(selectedConversation?.botPaused);
  const isMutedContact = Boolean(selectedConversation?.pausedByContact);
  const isOptedOut = Boolean(selectedConversation?.marketingOptOut);
  // Instagram and web threads hide the WhatsApp-only affordances: referral kit (wa.me
  // links), delivery ticks (no status webhooks) and attachments (not supported on those send paths
  // yet).
  const notWhatsappThread = selectedConversation != null && !isWhatsapp(selectedConversation);

  // Sort most-recent first; the backend list order isn't guaranteed.
  const sortedConversations = [...convList].sort((a, b) =>
    (b.updatedAt ?? "").localeCompare(a.updatedAt ?? ""),
  );

  // The server flag is the durable cross-device truth (owner_last_read_at, set when the thread's
  // latest page is fetched); the local readMap keeps the highlight clearing instantly on click
  // without waiting for the next list poll.
  const isUnread = (conv: Conversation): boolean =>
    conv.unread !== false &&
    conv.id !== selectedId &&
    conv.lastMessageRole === "USER" &&
    !!conv.lastMessageCreatedAt &&
    conv.lastMessageCreatedAt > (readMap[conv.id] ?? "");

  const markRead = useCallback((convId: string, iso: string | null | undefined) => {
    if (!iso) return;
    setReadMap((prev) => {
      if ((prev[convId] ?? "") >= iso) return prev;
      const next = { ...prev, [convId]: iso };
      try {
        window.localStorage.setItem(readStorageKey, JSON.stringify(next));
      } catch {
        // storage unavailable — highlight just won't persist across reloads
      }
      return next;
    });
  }, [readStorageKey]);

  // Load persisted read marks once per bot.
  useEffect(() => {
    try {
      const raw = window.localStorage.getItem(readStorageKey);
      setReadMap(raw ? JSON.parse(raw) : {});
    } catch {
      setReadMap({});
    }
  }, [readStorageKey]);

  // Apply the pending scroll instruction after messages render but before paint, so there is no
  // visible jump: stick to the latest message on open/new messages, or keep the reading position
  // anchored when older history is prepended.
  useLayoutEffect(() => {
    const el = messagesRef.current;
    const p = pendingScroll.current;
    if (!el || !p) return;
    if (p.type === "bottom") {
      el.scrollTop = el.scrollHeight;
    } else if (p.type === "preserve" && p.prevHeight != null) {
      el.scrollTop = el.scrollHeight - p.prevHeight;
    }
    pendingScroll.current = null;
  }, [messages]);

  // Poll the conversation list so new inbound messages reorder it and light up unread without a
  // manual refresh. Keep the currently-open conversation marked read as it receives messages.
  useEffect(() => {
    let cancelled = false;
    const load = async () => {
      try {
        const r = await fetch(`/api/bots/${id}/conversations`);
        const data = await r.json();
        if (!cancelled && Array.isArray(data)) {
          setConversations(data);
          if (selectedId) {
            const open = data.find((c: Conversation) => c.id === selectedId);
            if (open) markRead(selectedId, open.lastMessageCreatedAt ?? open.updatedAt);
          }
        }
      } catch {
        if (!cancelled) setConversations((prev) => prev ?? []);
      }
    };
    load();
    const handle = window.setInterval(load, 8000);
    return () => { cancelled = true; window.clearInterval(handle); };
  }, [id, selectedId, markRead]);

  // The supervisor's emails link to one conversation with ?c=<id>; open it once the list is in.
  const linkedOpened = useRef(false);
  useEffect(() => {
    if (linkedOpened.current || !conversations) return;
    linkedOpened.current = true;
    const wanted = new URLSearchParams(window.location.search).get("c");
    if (wanted && conversations.some((c) => c.id === wanted)) selectConversation(wanted);
    // selectConversation is rebuilt on every render; this runs once, on the first list.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [conversations]);

  // Poll the open conversation every 4s so WhatsApp 'statuses' webhook updates
  // (SENT → DELIVERED → READ) surface without a manual refresh. We stop polling
  // once every outbound message is READ — at that point nothing else can change.
  useEffect(() => {
    if (!selectedId) return;
    const allRead = messages.every(
      (m) => m.role === "USER" || m.deliveryStatus === "READ" || m.deliveryStatus === "FAILED",
    );
    if (allRead && messages.length > 0) return;

    const tick = async () => {
      try {
        const res = await fetch(`/api/conversations/${selectedId}/messages?limit=${MESSAGE_PAGE_SIZE}`);
        if (!res.ok) return;
        const fresh: Message[] = await res.json();
        // Only fetch the latest page; merge it into whatever (incl. paged-in history) is on screen.
        const el = messagesRef.current;
        const nearBottom = el ? el.scrollHeight - el.scrollTop - el.clientHeight < 80 : true;
        setMessages((prev) => {
          const merged = mergeMessages(prev, fresh);
          if (sameStatuses(prev, merged)) return prev;
          if (nearBottom) pendingScroll.current = { type: "bottom" };
          return merged;
        });
      } catch {
        // Network blip — next tick will retry.
      }
    };
    const handle = window.setInterval(tick, 4000);
    return () => window.clearInterval(handle);
  }, [selectedId, messages]);

  async function selectConversation(convId: string) {
    setSelectedId(convId);
    setHasMoreMessages(false);
    setThreadError(false);
    setThreadLoading(true);
    setMessages([]);
    const conv = convList.find((c) => c.id === convId);
    markRead(convId, conv?.lastMessageCreatedAt ?? conv?.updatedAt);
    try {
      const res = await fetch(`/api/conversations/${convId}/messages?limit=${MESSAGE_PAGE_SIZE}`);
      if (!res.ok) throw new Error();
      pendingScroll.current = { type: "bottom" };
      setMessages(await res.json());
      setHasMoreMessages(res.headers.get("X-Has-More-Messages") === "true");
      setReply("");
      setAttachment(null);
      if (attachmentInputRef.current) attachmentInputRef.current.value = "";
      setSendError("");
    } catch {
      setThreadError(true);
    } finally {
      setThreadLoading(false);
    }
  }

  // Page one older window above the oldest message on screen, keeping the viewport anchored so the
  // operator doesn't lose their place.
  async function loadEarlier() {
    if (!selectedId || loadingEarlier || messages.length === 0) return;
    setLoadingEarlier(true);
    try {
      const oldest = messages[0].createdAt;
      const res = await fetch(
        `/api/conversations/${selectedId}/messages?limit=${MESSAGE_PAGE_SIZE}&before=${encodeURIComponent(oldest)}`,
      );
      if (res.ok) {
        const older: Message[] = await res.json();
        const el = messagesRef.current;
        if (el) pendingScroll.current = { type: "preserve", prevHeight: el.scrollHeight };
        setMessages((prev) => mergeMessages(older, prev));
        setHasMoreMessages(res.headers.get("X-Has-More-Messages") === "true");
      }
    } catch {
      // Network blip — the button stays available to retry.
    } finally {
      setLoadingEarlier(false);
    }
  }

  // WhatsApp rejects images above 5 MB; the backend multipart ceiling bounds everything else.
  function attachmentTooBig(file: File): boolean {
    const limit = file.type.startsWith("image/") ? 5 * 1024 * 1024 : 10 * 1024 * 1024;
    return file.size > limit;
  }

  function pickAttachment(file: File | null) {
    if (file && attachmentTooBig(file)) {
      setSendError(
        file.type.startsWith("image/") ? t.attachTooBigImage : t.attachTooBigFile,
      );
      return;
    }
    setSendError("");
    setAttachment(file);
  }

  async function sendReply(e: FormEvent) {
    e.preventDefault();
    if (!selectedId || (!reply.trim() && !attachment)) return;

    setSending(true);
    setSendError("");

    try {
      let res: Response;
      if (attachment) {
        // Attachment path: multipart to the media endpoint; the typed text rides as the caption.
        const form = new FormData();
        form.append("file", attachment);
        if (reply.trim()) form.append("caption", reply.trim());
        res = await fetch(`/api/conversations/${selectedId}/media-messages`, {
          method: "POST",
          body: form,
        });
      } else {
        res = await fetch(`/api/conversations/${selectedId}/messages`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ content: reply.trim() }),
        });
      }

      if (!res.ok) {
        const data = await res.json().catch(() => ({}));
        throw new Error(data.error || t.somethingWentWrong);
      }

      const sent = await res.json();
      pendingScroll.current = { type: "bottom" };
      setMessages((current) => [...current, sent]);
      setConversations((current) =>
        (current ?? []).map((conv) =>
          conv.id === selectedId
            ? {
                ...conv,
                _count: { messages: conv._count.messages + 1 },
                messages: [sent],
                updatedAt: sent.createdAt,
                botPaused: true,
                botPausedAt: sent.createdAt,
              }
            : conv,
        ),
      );
      setReply("");
      setAttachment(null);
      if (attachmentInputRef.current) attachmentInputRef.current.value = "";
    } catch (error) {
      setSendError(error instanceof Error ? error.message : t.somethingWentWrong);
    } finally {
      setSending(false);
    }
  }

  async function clearAllConversations() {
    if (clearing) return;
    if (!window.confirm(t.clearConversationsConfirm)) return;
    setClearing(true);
    try {
      const res = await fetch(`/api/bots/${id}/conversations`, { method: "DELETE" });
      if (!res.ok) {
        setBroadcastMsg({ kind: "err", text: t.actionFailed });
        return;
      }
      setConversations([]);
      setSelectedId(null);
      setMessages([]);
      setReply("");
      setSendError("");
    } finally {
      setClearing(false);
    }
  }

  function startEditPhone(conv: Conversation) {
    setEditingPhoneId(conv.id);
    setPhoneDraft(conv.displayPhone ?? "");
    setPhoneError(null);
  }

  function cancelEditPhone() {
    setEditingPhoneId(null);
    setPhoneDraft("");
    setPhoneError(null);
  }

  async function savePhone(convId: string) {
    if (savingPhoneId) return;
    const trimmed = phoneDraft.trim();
    if (trimmed.length > DISPLAY_PHONE_MAX) {
      setPhoneError({ id: convId, message: t.maxChars.replace("{n}", String(DISPLAY_PHONE_MAX)) });
      return;
    }
    setSavingPhoneId(convId);
    setPhoneError(null);
    try {
      const res = await fetch(`/api/conversations/${convId}/display-phone`, {
        method: "PATCH",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ displayPhone: trimmed }),
      });
      if (!res.ok) {
        const data = await res.json().catch(() => ({}));
        setPhoneError({ id: convId, message: data.error || t.somethingWentWrong });
        return;
      }
      const updated = await res.json();
      setConversations((current) =>
        (current ?? []).map((conv) =>
          conv.id === convId ? { ...conv, displayPhone: updated.displayPhone ?? null } : conv,
        ),
      );
      setEditingPhoneId(null);
      setPhoneDraft("");
    } finally {
      setSavingPhoneId(null);
    }
  }

  function onPhoneKeyDown(e: KeyboardEvent<HTMLInputElement>, convId: string) {
    if (e.key === "Enter") {
      e.preventDefault();
      savePhone(convId);
    } else if (e.key === "Escape") {
      e.preventDefault();
      cancelEditPhone();
    }
  }

  async function dismissSupervision(
    path: "flag" | "supervisor-note",
    field: "flagReason" | "supervisorNote",
  ) {
    const convId = selectedId;
    if (!convId) return;
    const res = await fetch(`/api/conversations/${convId}/${path}`, { method: "DELETE" });
    if (!res.ok) {
      setBroadcastMsg({ kind: "err", text: t.actionFailed });
      return;
    }
    setConversations((current) =>
      (current ?? []).map((conv) => (conv.id === convId ? { ...conv, [field]: null } : conv)),
    );
  }

  async function togglePause() {
    if (!selectedId || togglingPause) return;
    setTogglingPause(true);
    try {
      const path = isPaused ? "resume" : "pause";
      const res = await fetch(`/api/conversations/${selectedId}/${path}`, { method: "POST" });
      if (!res.ok) {
        setBroadcastMsg({ kind: "err", text: t.actionFailed });
        return;
      }
      const updated = await res.json();
      setConversations((current) =>
        (current ?? []).map((conv) =>
          conv.id === selectedId
            ? {
                ...conv,
                botPaused: Boolean(updated.botPaused),
                botPausedAt: updated.botPausedAt ?? null,
                pausedByContact: Boolean(updated.pausedByContact),
              }
            : conv,
        ),
      );
    } finally {
      setTogglingPause(false);
    }
  }

  async function toggleMarketingOptOut() {
    if (!selectedId || togglingOptOut) return;
    const current = Boolean(selectedConversation?.marketingOptOut);
    setTogglingOptOut(true);
    try {
      const res = await fetch(`/api/conversations/${selectedId}/marketing-opt-out`, {
        method: "PATCH",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ optOut: !current }),
      });
      if (!res.ok) {
        setBroadcastMsg({ kind: "err", text: t.actionFailed });
        return;
      }
      const updated = await res.json();
      setConversations((cs) =>
        (cs ?? []).map((conv) =>
          conv.id === selectedId ? { ...conv, marketingOptOut: Boolean(updated.marketingOptOut) } : conv,
        ),
      );
    } finally {
      setTogglingOptOut(false);
    }
  }

  // Marks an order delivered for this customer → increments their purchase count (so the bot stops
  // treating them as a first-time buyer).
  async function markOrderDelivered() {
    if (!selectedId || markingDelivered) return;
    setMarkingDelivered(true);
    try {
      const res = await fetch(`/api/conversations/${selectedId}/order-delivered`, { method: "POST" });
      if (!res.ok) {
        setBroadcastMsg({ kind: "err", text: t.actionFailed });
        return;
      }
      const updated = await res.json();
      setConversations((cs) =>
        (cs ?? []).map((conv) =>
          conv.id === selectedId
            ? {
                ...conv,
                completedOrderCount: updated.completedOrderCount ?? (conv.completedOrderCount ?? 0) + 1,
                firstTimeBuyer: Boolean(updated.firstTimeBuyer),
              }
            : conv,
        ),
      );
    } finally {
      setMarkingDelivered(false);
    }
  }

  // Makes the bot forget this thread: from here on it answers as if the conversation had just
  // started. The bubbles stay — only the model's view of them is cleared — so a demo can be filmed
  // take after take from the same number.
  async function resetAiContext() {
    if (!selectedId || resettingContext) return;
    if (!window.confirm(t.resetContextConfirm)) return;
    setResettingContext(true);
    try {
      const res = await fetch(`/api/conversations/${selectedId}/reset-context`, { method: "POST" });
      if (res.ok) {
        // The reset also clears the saved facts (spec 2026-09-07 §6) — an open Memory panel would
        // otherwise keep showing the old draft and a later Save would re-write what reset just
        // cleared. Close it and drop the badge immediately rather than waiting for the next poll.
        setMemoryOpen(false);
        setMemoryDraft([]);
        setMemoryError(null);
        setConversations((prev) =>
          prev ? prev.map((conv) => (conv.id === selectedId ? { ...conv, customerMemory: [] } : conv)) : prev,
        );
      }
      setBroadcastMsg(
        res.ok
          ? { kind: "ok", text: t.resetContextDone }
          : { kind: "err", text: t.actionFailed },
      );
    } finally {
      setResettingContext(false);
    }
  }

  // The Memory panel edits a local draft and saves the whole list (replace semantics, spec
  // 2026-09-07 §6). Opening seeds the draft from the selected conversation so a stale draft can
  // never be saved against a different thread.
  function openMemory() {
    if (!selectedConversation) return;
    setMemoryDraft((selectedConversation.customerMemory ?? []).map((f) => ({ key: f.key, value: f.value })));
    setMemoryError(null);
    setMemoryOpen(true);
  }

  function updateMemoryFact(index: number, patch: Partial<{ key: string; value: string }>) {
    setMemoryDraft((draft) => draft.map((f, i) => (i === index ? { ...f, ...patch } : f)));
  }

  async function saveMemory() {
    if (!selectedId || savingMemory) return;
    const facts = memoryDraft
      .map((f) => ({ key: f.key.trim(), value: f.value.trim() }))
      .filter((f) => f.key.length > 0 || f.value.length > 0);
    if (facts.some((f) => f.key.length === 0)) {
      setMemoryError(t.memoryKeyRequired);
      return;
    }
    setSavingMemory(true);
    setMemoryError(null);
    try {
      const res = await fetch(`/api/conversations/${selectedId}/memory`, {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ facts }),
      });
      if (!res.ok) {
        const data = await res.json().catch(() => ({}));
        setMemoryError(data?.error || t.actionFailed);
        return;
      }
      const updated = await res.json();
      const memory: CustomerMemoryFact[] = Array.isArray(updated?.customerMemory) ? updated.customerMemory : [];
      setConversations((prev) =>
        prev ? prev.map((conv) => (conv.id === selectedId ? { ...conv, customerMemory: memory } : conv)) : prev,
      );
      setMemoryOpen(false);
      setBroadcastMsg({ kind: "ok", text: t.memorySaved });
    } finally {
      setSavingMemory(false);
    }
  }

  // Close the referral-code editor whenever the selected conversation changes, so an open draft
  // can never be saved against the wrong conversation.
  useEffect(() => {
    setEditingReferralCode(false);
    setReferralCodeDraft("");
    setReferralCodeError(null);
    setCopiedReferralLink(false);
    setKitFeedback(null);
    setMemoryOpen(false);
    setMemoryError(null);
  }, [selectedId]);

  // The bot's own WhatsApp (business) number — the recipient of every referral share link. Fetched
  // once so we can build the wa.me deep link locally. The referrer's number never enters the link.
  useEffect(() => {
    let cancelled = false;
    (async () => {
      try {
        const r = await fetch(`/api/bots/${id}`);
        if (!r.ok) return;
        const data = await r.json();
        if (!cancelled) {
          setBotWhatsappNumber(typeof data?.whatsappNumber === "string" ? data.whatsappNumber : null);
        }
      } catch {
        // best-effort; the copy-link button simply won't show if we can't resolve the number
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [id]);

  // Builds the click-to-chat deep link a referrer shares: it opens a chat with the BUSINESS number,
  // pre-filled with "Vengo invitado por <CODE>" so the bot's interceptor recognises the referral.
  function referralShareLink(code: string): string | null {
    const digits = (botWhatsappNumber ?? "").replace(/\D/g, "");
    if (!digits) return null;
    const message = `¡Hola! Quiero mi descuento. Vengo invitado por ${code}`;
    return `https://wa.me/${digits}?text=${encodeURIComponent(message)}`;
  }

  async function copyReferralLink(code: string) {
    const link = referralShareLink(code);
    if (!link) return;
    try {
      await navigator.clipboard.writeText(link);
      setCopiedReferralLink(true);
      setTimeout(() => setCopiedReferralLink(false), 1500);
    } catch {
      // clipboard may be unavailable (insecure context); the link is still selectable in the title
    }
  }

  // Asks the backend to WhatsApp the referrer their share link + how-it-works instructions.
  async function sendReferralKit() {
    if (!selectedId || sendingKit) return;
    setSendingKit(true);
    setKitFeedback(null);
    try {
      const res = await fetch(`/api/conversations/${selectedId}/referral-kit`, { method: "POST" });
      if (res.ok) {
        setKitFeedback({ kind: "ok", text: t.referralKitSent });
      } else {
        const data = await res.json().catch(() => ({}));
        const reason = data?.reason;
        const text =
          reason === "OUTSIDE_WINDOW"
            ? t.referralKitOutsideWindow
            : reason === "NO_CODE"
              ? t.referralKitNoCode
              : reason === "NO_WHATSAPP_NUMBER"
                ? t.referralKitNoNumber
                : t.referralKitError;
        setKitFeedback({ kind: "err", text });
      }
    } catch {
      setKitFeedback({ kind: "err", text: t.referralKitError });
    } finally {
      setSendingKit(false);
    }
  }

  function startEditReferralCode() {
    setReferralCodeDraft(selectedConversation?.referralCode ?? "");
    setReferralCodeError(null);
    setEditingReferralCode(true);
  }

  function cancelEditReferralCode() {
    setEditingReferralCode(false);
    setReferralCodeDraft("");
    setReferralCodeError(null);
  }

  async function saveReferralCode() {
    if (!selectedId || savingReferralCode) return;
    const code = referralCodeDraft.trim().toUpperCase();
    setSavingReferralCode(true);
    setReferralCodeError(null);
    try {
      const res = await fetch(`/api/conversations/${selectedId}/referral-code`, {
        method: "PATCH",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ referralCode: code }),
      });
      if (!res.ok) {
        const data = await res.json().catch(() => ({}));
        setReferralCodeError(data.error || t.somethingWentWrong);
        return;
      }
      const updated = await res.json();
      setConversations((cs) =>
        (cs ?? []).map((conv) =>
          conv.id === selectedId ? { ...conv, referralCode: updated.referralCode ?? null } : conv,
        ),
      );
      setEditingReferralCode(false);
      setReferralCodeDraft("");
    } finally {
      setSavingReferralCode(false);
    }
  }

  function onReferralCodeKeyDown(e: KeyboardEvent<HTMLInputElement>) {
    if (e.key === "Enter") {
      e.preventDefault();
      saveReferralCode();
    } else if (e.key === "Escape") {
      e.preventDefault();
      cancelEditReferralCode();
    }
  }

  // Soft-removes a contact from the list. The backend hides it (also dropping it from announcements)
  // and restores it automatically if the contact messages again, so we just drop it from local state.
  async function removeConversation(conv: Conversation) {
    if (removingId) return;
    if (!window.confirm(t.removeFromListConfirm)) return;
    setRemovingId(conv.id);
    try {
      const res = await fetch(`/api/conversations/${conv.id}`, { method: "DELETE" });
      if (!res.ok) {
        setBroadcastMsg({ kind: "err", text: t.actionFailed });
        return;
      }
      setConversations((current) => (current ?? []).filter((c) => c.id !== conv.id));
      if (selectedId === conv.id) {
        setSelectedId(null);
        setMessages([]);
        setReply("");
        setSendError("");
      }
    } finally {
      setRemovingId(null);
    }
  }

  return (
    <div>
      <div className="flex items-center justify-between flex-wrap mb-4 md:mb-6 gap-3">
        <h1 className="text-xl md:text-2xl font-bold">{t.conversations}</h1>
        <div className="flex items-center gap-2 flex-wrap">
          {broadcastMsg && (
            <span className={`text-xs ${broadcastMsg.kind === "ok" ? "text-green-700 dark:text-green-400" : "text-red-600 dark:text-red-400"}`}>
              {broadcastMsg.text}
            </span>
          )}
          <Link
            href={`/bots/${id}/announcements`}
            className="text-xs font-medium px-3 py-1.5 rounded-lg border border-zinc-200 dark:border-zinc-700 text-zinc-700 dark:text-zinc-200 hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors"
          >
            {t.announcementReportsLink}
          </Link>
          <button
            type="button"
            onClick={() => setShowComposer(true)}
            disabled={convList.length === 0}
            className="text-xs font-medium px-3 py-1.5 rounded-lg bg-[#25D366] text-[#052e16] hover:bg-[#1ebe5d] transition-colors disabled:opacity-50"
          >
            {t.announcementButton}
          </button>
          <button
            type="button"
            onClick={clearAllConversations}
            disabled={clearing || convList.length === 0}
            className="text-xs font-medium px-3 py-1.5 rounded-lg bg-red-50 dark:bg-red-900/30 text-red-700 dark:text-red-300 hover:bg-red-100 dark:hover:bg-red-900/50 transition-colors disabled:opacity-50"
          >
            {t.clearConversations}
          </button>
        </div>
      </div>

      <div className="flex flex-col md:flex-row gap-4 min-h-[400px] md:min-h-[500px]">
        {/* Conversation List */}
        <div className={`w-full md:w-72 bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 overflow-hidden ${selectedId ? "hidden md:block" : ""}`}>
          {conversations === null ? (
            <div aria-hidden="true">
              {[0, 1, 2, 3].map((i) => (
                <div key={i} className="p-4 border-b border-zinc-50 dark:border-zinc-800 space-y-2">
                  <div className="h-3.5 w-28 rounded bg-zinc-100 dark:bg-zinc-800 animate-pulse motion-reduce:animate-none" />
                  <div className="h-3 w-40 rounded bg-zinc-100 dark:bg-zinc-800 animate-pulse motion-reduce:animate-none" />
                </div>
              ))}
            </div>
          ) : convList.length === 0 ? (
            <p className="p-4 text-sm text-zinc-500 dark:text-zinc-400">{t.noConversations}</p>
          ) : (
            sortedConversations.map((conv) => {
              const isEditing = editingPhoneId === conv.id;
              const isSaving = savingPhoneId === conv.id;
              const unread = isUnread(conv);
              return (
                <div
                  key={conv.id}
                  onClick={() => {
                    if (!isEditing) selectConversation(conv.id);
                  }}
                  className={`w-full text-left p-4 border-b border-zinc-50 dark:border-zinc-800 hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors cursor-pointer ${
                    selectedId === conv.id ? "bg-[#f0fdf4] dark:bg-green-900/20" : ""
                  }`}
                >
                  <div className="flex items-center justify-between gap-2">
                    {isEditing ? (
                      <div className="flex items-center gap-1 flex-1" onClick={(e) => e.stopPropagation()}>
                        <input
                          type="text"
                          value={phoneDraft}
                          onChange={(e) => setPhoneDraft(e.target.value)}
                          onKeyDown={(e) => onPhoneKeyDown(e, conv.id)}
                          maxLength={DISPLAY_PHONE_MAX}
                          autoFocus
                          disabled={isSaving}
                          className="flex-1 min-w-0 text-sm font-medium border border-zinc-300 dark:border-zinc-700 dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500 rounded px-2 py-1 outline-none focus:ring-2 focus:ring-[#25D366]"
                        />
                        <button
                          type="button"
                          onClick={() => savePhone(conv.id)}
                          disabled={isSaving}
                          className="text-xs font-medium text-green-700 dark:text-[#25D366] px-1.5 py-1 hover:underline disabled:opacity-50"
                          aria-label={t.save}
                        >
                          ✓
                        </button>
                        <button
                          type="button"
                          onClick={cancelEditPhone}
                          disabled={isSaving}
                          className="text-xs font-medium text-zinc-500 dark:text-zinc-400 px-1.5 py-1 hover:underline disabled:opacity-50"
                          aria-label={t.cancel}
                        >
                          ✕
                        </button>
                      </div>
                    ) : (
                      <div className="flex items-center gap-1.5 min-w-0 flex-1">
                        {unread && (
                          <span
                            className="flex-shrink-0 w-2 h-2 rounded-full bg-[#25D366]"
                            aria-label={t.unreadLabel}
                            title={t.unreadLabel}
                          />
                        )}
                        <p className={`text-sm truncate dark:text-zinc-100 ${unread ? "font-bold text-zinc-900" : "font-medium"}`}>
                          {conversationLabel(conv)}
                        </p>
                        {isInstagram(conv) && (
                          <span
                            className="flex-shrink-0 text-xs font-bold uppercase tracking-wide text-fuchsia-700 dark:text-fuchsia-300 bg-fuchsia-100 dark:bg-fuchsia-900/30 px-1.5 py-0.5 rounded-full"
                            title="Instagram"
                          >
                            IG
                          </span>
                        )}
                        {isWeb(conv) && (
                          <span
                            className="flex-shrink-0 text-xs font-bold uppercase tracking-wide text-sky-700 dark:text-sky-300 bg-sky-100 dark:bg-sky-900/30 px-1.5 py-0.5 rounded-full"
                            title={t.webChannelLabel}
                          >
                            Web
                          </span>
                        )}
                        <button
                          type="button"
                          onClick={(e) => {
                            e.stopPropagation();
                            startEditPhone(conv);
                          }}
                          className="text-zinc-500 dark:text-zinc-400 hover:text-zinc-700 dark:hover:text-zinc-200 transition-colors flex-shrink-0"
                          aria-label={t.editContactName}
                          title={t.editContactName}
                        >
                          <svg
                            xmlns="http://www.w3.org/2000/svg"
                            width="14"
                            height="14"
                            viewBox="0 0 24 24"
                            fill="none"
                            stroke="currentColor"
                            strokeWidth="2"
                            strokeLinecap="round"
                            strokeLinejoin="round"
                          >
                            <path d="M12 20h9" />
                            <path d="M16.5 3.5a2.121 2.121 0 1 1 3 3L7 19l-4 1 1-4 12.5-12.5z" />
                          </svg>
                        </button>
                        <button
                          type="button"
                          onClick={(e) => {
                            e.stopPropagation();
                            removeConversation(conv);
                          }}
                          disabled={removingId === conv.id}
                          className="text-zinc-500 dark:text-zinc-400 hover:text-red-600 dark:hover:text-red-400 transition-colors flex-shrink-0 disabled:opacity-50"
                          aria-label={t.removeFromList}
                          title={t.removeFromList}
                        >
                          <svg
                            xmlns="http://www.w3.org/2000/svg"
                            width="14"
                            height="14"
                            viewBox="0 0 24 24"
                            fill="none"
                            stroke="currentColor"
                            strokeWidth="2"
                            strokeLinecap="round"
                            strokeLinejoin="round"
                          >
                            <polyline points="3 6 5 6 21 6" />
                            <path d="M19 6l-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6m3 0V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2" />
                          </svg>
                        </button>
                      </div>
                    )}
                    {conv.botPaused && !conv.pausedByContact && !isEditing && (
                      <span className="text-xs font-semibold uppercase tracking-wide text-amber-700 dark:text-amber-200 bg-amber-100 dark:bg-amber-900/20 px-2 py-0.5 rounded-full whitespace-nowrap">
                        {t.botPaused}
                      </span>
                    )}
                    {conv.pausedByContact && !isEditing && (
                      <span className="text-xs font-semibold uppercase tracking-wide text-amber-700 dark:text-amber-200 bg-amber-100 dark:bg-amber-900/20 px-2 py-0.5 rounded-full whitespace-nowrap">
                        {t.mutedContact}
                      </span>
                    )}
                    {conv.ownerThread && !isEditing && (
                      <span className="text-xs font-medium text-zinc-600 dark:text-zinc-400 bg-zinc-200 dark:bg-zinc-800 px-2 py-0.5 rounded-full whitespace-nowrap">
                        {t.ownerThreadUnlinked}
                      </span>
                    )}
                    {conv.marketingOptOut && !isEditing && (
                      <span className="text-xs font-semibold uppercase tracking-wide text-zinc-600 dark:text-zinc-400 bg-zinc-200 dark:bg-zinc-800 px-2 py-0.5 rounded-full whitespace-nowrap">
                        {t.marketingOptedOut}
                      </span>
                    )}
                  </div>
                  {/* The raw contact id (phone digits, or the IG handle) stays visible whenever the row is
                      labelled by something else — an operator display label or the customer's profile
                      name — so the underlying contact is always identifiable. */}
                  {conversationLabel(conv) !== rawContactId(conv) && (
                    <p className="text-xs text-zinc-500 dark:text-zinc-400 font-mono mt-0.5 truncate">
                      {rawContactId(conv)}
                    </p>
                  )}
                  {phoneError?.id === conv.id && (
                    <p className="text-xs text-red-600 dark:text-red-400 mt-1">{phoneError.message}</p>
                  )}
                  <p className="text-xs text-zinc-500 dark:text-zinc-400 mt-1">
                    {conv._count.messages} {t.messages}
                  </p>
                  {/* On its own line: a second badge beside "paused" squeezes the name away. */}
                  {conv.flagReason && (
                    <p className="text-xs mt-1 line-clamp-2 break-words text-amber-700 dark:text-amber-200">
                      <span className="font-semibold">{t.supervisorFlagged}:</span> {conv.flagReason}
                    </p>
                  )}
                  {conv.messages[0] && (
                    <p className={`text-xs mt-1 truncate ${unread ? "text-zinc-800 dark:text-zinc-200 font-medium" : "text-zinc-500 dark:text-zinc-400"}`}>
                      <ChatText content={conv.messages[0].content} />
                    </p>
                  )}
                </div>
              );
            })
          )}
        </div>

        {/* Messages */}
        <div className={`flex-1 bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-4 flex-col min-h-[360px] ${selectedId ? "flex" : "hidden md:flex"}`}>
          {!selectedId ? (
            <p className="text-sm text-zinc-500 dark:text-zinc-400 text-center mt-8">{t.selectConversation}</p>
          ) : (
            <>
              <div className="flex items-center justify-between mb-3 pb-3 border-b border-zinc-100 dark:border-zinc-800 gap-2">
                <div className="text-xs text-zinc-500 dark:text-zinc-400 min-w-0 flex items-center gap-2 flex-wrap">
                  {selectedConversation &&
                    ((selectedConversation.completedOrderCount ?? 0) === 0 ? (
                      <span className="font-medium text-green-700 dark:text-[#25D366]">{t.firstTimeBuyer}</span>
                    ) : (
                      <span className="font-medium text-zinc-600 dark:text-zinc-300">
                        {selectedConversation.completedOrderCount} {t.purchasesWord}
                      </span>
                    ))}
                  {isPaused && (
                    <span className="font-medium text-amber-700 dark:text-amber-300">
                      {isMutedContact ? t.mutedContactNotice : t.botPausedNotice}
                    </span>
                  )}
                  {isOptedOut && (
                    <span className="font-medium text-zinc-600 dark:text-zinc-300">{t.marketingOptOutHint}</span>
                  )}
                </div>
                <div className="flex items-center gap-2 flex-shrink-0">
                  <button
                    type="button"
                    onClick={() => setSelectedId(null)}
                    aria-label={t.conversations}
                    className="md:hidden text-zinc-500 dark:text-zinc-400 hover:text-zinc-800 dark:hover:text-zinc-100 px-1.5 py-1.5 rounded-lg transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]"
                  >
                    <svg className="w-4 h-4" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                      <path d="m15 18-6-6 6-6" />
                    </svg>
                  </button>
                  <button
                    type="button"
                    onClick={markOrderDelivered}
                    disabled={markingDelivered}
                    title={t.markDeliveredHint}
                    className="text-xs font-medium px-3 py-1.5 rounded-lg transition-colors disabled:opacity-50 bg-[#25D366]/10 dark:bg-[#25D366]/15 text-green-700 dark:text-[#25D366] hover:bg-[#25D366]/20 dark:hover:bg-[#25D366]/25"
                  >
                    {t.markDelivered}
                  </button>
                  <button
                    type="button"
                    onClick={resetAiContext}
                    disabled={resettingContext}
                    title={t.resetContextHint}
                    className="text-xs font-medium px-3 py-1.5 rounded-lg transition-colors disabled:opacity-50 bg-zinc-100 dark:bg-zinc-800 text-zinc-700 dark:text-zinc-200 hover:bg-zinc-200 dark:hover:bg-zinc-700"
                  >
                    {t.resetContext}
                  </button>
                  <button
                    type="button"
                    onClick={() => (memoryOpen ? setMemoryOpen(false) : openMemory())}
                    title={t.memoryPanelHint}
                    aria-expanded={memoryOpen}
                    className="text-xs font-medium px-3 py-1.5 rounded-lg transition-colors disabled:opacity-50 bg-zinc-100 dark:bg-zinc-800 text-zinc-700 dark:text-zinc-200 hover:bg-zinc-200 dark:hover:bg-zinc-700"
                  >
                    {t.memoryPanel}
                    {(selectedConversation?.customerMemory?.length ?? 0) > 0 && (
                      <span className="ml-1 text-zinc-500 dark:text-zinc-400">
                        {selectedConversation?.customerMemory?.length}
                      </span>
                    )}
                  </button>
                  <button
                    type="button"
                    onClick={toggleMarketingOptOut}
                    disabled={togglingOptOut}
                    title={t.marketingOptOutHint}
                    className={`text-xs font-medium px-3 py-1.5 rounded-lg transition-colors disabled:opacity-50 ${
                      isOptedOut
                        ? "bg-zinc-700 dark:bg-zinc-600 text-white hover:bg-zinc-800 dark:hover:bg-zinc-500"
                        : "bg-zinc-100 dark:bg-zinc-800 text-zinc-700 dark:text-zinc-200 hover:bg-zinc-200 dark:hover:bg-zinc-700"
                    }`}
                  >
                    {isOptedOut ? t.marketingOptInAction : t.marketingOptOutAction}
                  </button>
                  <button
                    type="button"
                    onClick={togglePause}
                    disabled={togglingPause}
                    className={`text-xs font-medium px-3 py-1.5 rounded-lg transition-colors disabled:opacity-50 ${
                      isPaused
                        ? "bg-[#25D366] text-[#052e16] hover:bg-[#1ebe5d]"
                        : "bg-amber-100 dark:bg-amber-900/20 text-amber-800 dark:text-amber-200 hover:bg-amber-200 dark:hover:bg-amber-900/40"
                    }`}
                  >
                    {isPaused ? (isMutedContact ? t.unmuteAndResume : t.resumeBot) : t.pauseBot}
                  </button>
                </div>
              </div>
              {([
                ["flag", t.supervisorFlagged, selectedConversation?.flagReason, "flagReason"],
                ["supervisor-note", t.supervisorNoteLabel, selectedConversation?.supervisorNote, "supervisorNote"],
              ] as const).map(([path, label, text, field]) =>
                text ? (
                  <div
                    key={path}
                    className="mb-3 flex items-start gap-3 rounded-lg border border-zinc-200 dark:border-zinc-700 p-3 text-sm"
                  >
                    <p className="min-w-0 flex-1 break-words">
                      <span className="font-medium">{label}: </span>
                      {text}
                    </p>
                    <button
                      type="button"
                      onClick={() => dismissSupervision(path, field)}
                      className="shrink-0 rounded px-1 font-medium text-zinc-500 dark:text-zinc-400 hover:text-zinc-900 dark:hover:text-zinc-100 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]"
                    >
                      {t.supervisorDismiss}
                    </button>
                  </div>
                ) : null,
              )}
              {memoryOpen && (
                <div className="mb-3 rounded-lg border border-zinc-200 dark:border-zinc-700 p-3 text-sm">
                  <p className="text-xs text-zinc-500 dark:text-zinc-400 mb-2">{t.memoryPanelHint}</p>
                  {memoryDraft.length === 0 && (
                    <p className="text-xs text-zinc-500 dark:text-zinc-400 mb-2">{t.memoryEmpty}</p>
                  )}
                  <ul className="space-y-2">
                    {memoryDraft.map((fact, index) => (
                      <li key={index} className="flex gap-2 items-start">
                        <input
                          type="text"
                          value={fact.key}
                          maxLength={40}
                          placeholder={t.memoryKeyPlaceholder}
                          aria-label={t.memoryKeyPlaceholder}
                          onChange={(e) => updateMemoryFact(index, { key: e.target.value })}
                          className="w-2/5 rounded-lg border border-zinc-200 dark:border-zinc-700 bg-transparent px-2 py-1.5 text-sm focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]"
                        />
                        <input
                          type="text"
                          value={fact.value}
                          maxLength={200}
                          placeholder={t.memoryValuePlaceholder}
                          aria-label={t.memoryValuePlaceholder}
                          onChange={(e) => updateMemoryFact(index, { value: e.target.value })}
                          className="flex-1 rounded-lg border border-zinc-200 dark:border-zinc-700 bg-transparent px-2 py-1.5 text-sm focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]"
                        />
                        <button
                          type="button"
                          onClick={() => setMemoryDraft((d) => d.filter((_, i) => i !== index))}
                          aria-label={t.memoryRemoveFact}
                          title={t.memoryRemoveFact}
                          className="text-xs px-2 py-1.5 rounded-lg text-zinc-500 dark:text-zinc-400 hover:text-zinc-800 dark:hover:text-zinc-100 hover:bg-zinc-100 dark:hover:bg-zinc-800"
                        >
                          ×
                        </button>
                      </li>
                    ))}
                  </ul>
                  {memoryError && <p className="mt-2 text-xs text-red-600 dark:text-red-400">{memoryError}</p>}
                  <div className="mt-3 flex items-center gap-2">
                    <button
                      type="button"
                      disabled={memoryDraft.length >= 20}
                      onClick={() => setMemoryDraft((d) => [...d, { key: "", value: "" }])}
                      className="text-xs font-medium px-3 py-1.5 rounded-lg bg-zinc-100 dark:bg-zinc-800 text-zinc-700 dark:text-zinc-200 hover:bg-zinc-200 dark:hover:bg-zinc-700 disabled:opacity-50"
                    >
                      {t.memoryAddFact}
                    </button>
                    <button
                      type="button"
                      onClick={saveMemory}
                      disabled={savingMemory}
                      className="text-xs font-medium px-3 py-1.5 rounded-lg bg-[#25D366] text-[#052e16] hover:bg-[#1ebe5d] disabled:opacity-50"
                    >
                      {t.memorySave}
                    </button>
                    <button
                      type="button"
                      onClick={() => setMemoryOpen(false)}
                      className="text-xs font-medium px-3 py-1.5 rounded-lg text-zinc-600 dark:text-zinc-300 hover:bg-zinc-100 dark:hover:bg-zinc-800"
                    >
                      {t.memoryCancel}
                    </button>
                  </div>
                </div>
              )}
              {!notWhatsappThread && (
              <div className="flex items-center gap-2 mb-3 text-xs flex-wrap">
                <span className="text-zinc-500 dark:text-zinc-400 font-medium">{t.referralCodeLabel}:</span>
                {editingReferralCode ? (
                  <>
                    <input
                      type="text"
                      value={referralCodeDraft}
                      onChange={(e) => setReferralCodeDraft(e.target.value)}
                      onKeyDown={onReferralCodeKeyDown}
                      placeholder={t.referralCodePlaceholder}
                      maxLength={32}
                      autoFocus
                      className="w-44 text-sm font-medium border border-zinc-300 dark:border-zinc-700 dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500 rounded px-2 py-1 outline-none focus:ring-2 focus:ring-[#25D366] uppercase"
                    />
                    <button
                      type="button"
                      onClick={saveReferralCode}
                      disabled={savingReferralCode}
                      className="text-xs font-medium text-green-700 dark:text-[#25D366] px-1.5 py-1 hover:underline disabled:opacity-50"
                    >
                      {t.referralCodeSave}
                    </button>
                    <button
                      type="button"
                      onClick={cancelEditReferralCode}
                      disabled={savingReferralCode}
                      className="text-xs font-medium text-zinc-500 dark:text-zinc-400 px-1.5 py-1 hover:underline disabled:opacity-50"
                    >
                      {t.referralCodeCancel}
                    </button>
                    {referralCodeError && <span className="text-red-600 dark:text-red-400">{referralCodeError}</span>}
                  </>
                ) : (
                  <>
                    <button
                      type="button"
                      onClick={startEditReferralCode}
                      className="inline-flex items-center gap-1.5 text-xs font-medium text-green-700 dark:text-[#25D366] hover:underline"
                    >
                      {selectedConversation?.referralCode ? (
                        <span className="font-mono font-semibold tracking-wide text-zinc-800 dark:text-zinc-200">
                          {selectedConversation.referralCode}
                        </span>
                      ) : (
                        <span className="text-zinc-500 dark:text-zinc-400">{t.referralCodeNone}</span>
                      )}
                      <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                        <path d="M12 20h9" />
                        <path d="M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4Z" />
                      </svg>
                    </button>
                    {selectedConversation?.referralCode &&
                      referralShareLink(selectedConversation.referralCode) && (
                        <button
                          type="button"
                          onClick={() => copyReferralLink(selectedConversation.referralCode!)}
                          title={referralShareLink(selectedConversation.referralCode) ?? undefined}
                          className="inline-flex items-center gap-1 text-xs font-medium text-zinc-600 dark:text-zinc-300 hover:text-green-700 dark:hover:text-[#25D366] hover:underline"
                        >
                          <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                            <rect x="9" y="9" width="13" height="13" rx="2" ry="2" />
                            <path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1" />
                          </svg>
                          {copiedReferralLink ? t.referralShareCopied : t.referralShareCopy}
                        </button>
                      )}
                    {selectedConversation?.referralCode && (
                      <button
                        type="button"
                        onClick={sendReferralKit}
                        disabled={sendingKit}
                        className="inline-flex items-center gap-1 text-xs font-medium text-zinc-600 dark:text-zinc-300 hover:text-green-700 dark:hover:text-[#25D366] hover:underline disabled:opacity-50"
                      >
                        <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                          <line x1="22" y1="2" x2="11" y2="13" />
                          <polygon points="22 2 15 22 11 13 2 9 22 2" />
                        </svg>
                        {t.referralKitSend}
                      </button>
                    )}
                    {kitFeedback && (
                      <span className={kitFeedback.kind === "ok" ? "text-green-700 dark:text-[#25D366]" : "text-red-600 dark:text-red-400"}>
                        {kitFeedback.text}
                      </span>
                    )}
                  </>
                )}
              </div>
              )}
              <div className="flex items-center gap-3 mb-2 text-xs text-zinc-500 dark:text-zinc-400 flex-wrap">
                <span className="inline-flex items-center gap-1">
                  <span className="inline-block w-2.5 h-2.5 rounded-full bg-white dark:bg-zinc-800 border border-zinc-300 dark:border-zinc-600" />
                  {t.senderLegendCustomer}
                </span>
                <span className="inline-flex items-center gap-1">
                  <span className="inline-block w-2.5 h-2.5 rounded-full bg-[#DCF8C6] dark:bg-green-900/40 border border-zinc-300 dark:border-zinc-600" />
                  {t.senderLegendBot}
                </span>
                <span className="inline-flex items-center gap-1">
                  <span className="inline-block w-2.5 h-2.5 rounded-full bg-amber-100 dark:bg-amber-900/20 border border-amber-300 dark:border-amber-700" />
                  {t.senderLegendOwner}
                </span>
              </div>
              <div ref={messagesRef} className="space-y-3 flex-1 min-h-0 max-h-[60vh] overflow-y-auto pr-1">
                {threadLoading && (
                  <div className="space-y-3" aria-hidden="true">
                    <div className="h-12 w-3/5 rounded-2xl bg-zinc-100 dark:bg-zinc-800 animate-pulse motion-reduce:animate-none" />
                    <div className="h-12 w-1/2 ml-auto rounded-2xl bg-zinc-100 dark:bg-zinc-800 animate-pulse motion-reduce:animate-none" />
                    <div className="h-12 w-2/3 rounded-2xl bg-zinc-100 dark:bg-zinc-800 animate-pulse motion-reduce:animate-none" />
                  </div>
                )}
                {threadError && !threadLoading && (
                  <div className="text-center pt-8">
                    <p className="text-sm text-zinc-700 dark:text-zinc-200">{t.threadLoadError}</p>
                    <button
                      type="button"
                      onClick={() => selectedId && selectConversation(selectedId)}
                      className="mt-3 bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 dark:focus-visible:ring-offset-zinc-900"
                    >
                      {t.retry}
                    </button>
                  </div>
                )}
                {hasMoreMessages && (
                  <div className="flex justify-center pb-1">
                    <button
                      type="button"
                      onClick={loadEarlier}
                      disabled={loadingEarlier}
                      className="text-xs font-medium text-zinc-500 dark:text-zinc-400 hover:text-green-700 dark:hover:text-[#25D366] hover:underline disabled:opacity-50"
                    >
                      {loadingEarlier ? t.loadingEarlierMessages : t.loadEarlierMessages}
                    </button>
                  </div>
                )}
                {messages.map((msg) => {
                  const isCustomer = msg.role === "USER";
                  const isOwner = msg.role === "OWNER";
                  const outbound = !isCustomer;
                  // Three outbound sender types share the business side of the thread but are tinted
                  // distinctly: the bot's automated replies (light green), operator manual replies
                  // (also green, with a "Manual reply" label) and messages the owner typed straight
                  // from the WhatsApp app on their phone (amber, with an explicit label).
                  const bubbleClass = isCustomer
                    ? "bg-white dark:bg-zinc-800 dark:text-zinc-100 border border-zinc-200 dark:border-zinc-700 rounded-tl-sm"
                    : isOwner
                      ? "bg-amber-100 dark:bg-amber-900/20 dark:text-amber-100 border border-amber-200 dark:border-amber-800 ml-auto rounded-tr-sm"
                      : "bg-[#DCF8C6] dark:bg-green-900/40 dark:text-green-100 ml-auto rounded-tr-sm";
                  return (
                    <div
                      key={msg.id}
                      className={`max-w-[70%] px-4 py-2 rounded-2xl text-sm ${bubbleClass}`}
                    >
                      {isOwner && (
                        <p className="text-xs font-semibold text-amber-700 dark:text-amber-300 mb-1">
                          {t.ownerFromPhoneLabel}
                        </p>
                      )}
                      {msg.mediaType === "IMAGE" && (
                        <ConversationImage
                          src={msg.mediaAvailable ? `/api/conversations/${selectedId}/media/${msg.id}` : null}
                          filename={msg.mediaFilename}
                        />
                      )}
                      {msg.mediaType === "DOCUMENT" && msg.mediaAvailable && (
                        <a
                          href={`/api/conversations/${selectedId}/media/${msg.id}`}
                          className="flex items-center gap-2 rounded-lg border border-zinc-200 dark:border-zinc-600 bg-white/60 dark:bg-zinc-900/40 px-3 py-2 mb-1 text-xs font-medium hover:underline"
                        >
                          <svg className="w-3.5 h-3.5 shrink-0" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                            <path d="m21.44 11.05-9.19 9.19a6 6 0 0 1-8.49-8.49l8.57-8.57A4 4 0 1 1 18 8.84l-8.59 8.57a2 2 0 0 1-2.83-2.83l8.49-8.48" />
                          </svg>
                          {msg.mediaFilename || t.documentLabel}
                        </a>
                      )}
                      {!isMediaPlaceholder(msg) && (
                        <p className="whitespace-pre-wrap wrap-anywhere"><ChatText content={msg.content} /></p>
                      )}
                      {msg.manualReply && (
                        <p className="text-xs font-medium text-green-700 dark:text-[#25D366] mt-1 text-right">{t.manualReplyLabel}</p>
                      )}
                      <div className="flex items-center justify-end gap-1 mt-1">
                        <span className="text-xs text-zinc-500 dark:text-zinc-400">
                          {new Date(msg.createdAt).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" })}
                        </span>
                        {outbound && !isOwner && !notWhatsappThread && (
                          <DeliveryTicks status={msg.deliveryStatus} />
                        )}
                      </div>
                      {outbound && msg.deliveryStatus === "FAILED" && msg.failureReason && (
                        <p className="text-xs text-red-600 dark:text-red-400 mt-1">{msg.failureReason}</p>
                      )}
                    </div>
                  );
                })}
              </div>

              <form onSubmit={sendReply} className="mt-4 border-t border-zinc-100 dark:border-zinc-800 pt-4 space-y-2">
                <textarea
                  value={reply}
                  onChange={(e) => setReply(e.target.value)}
                  placeholder={t.replyPlaceholder}
                  rows={3}
                  className="w-full rounded-xl border border-zinc-200 dark:border-zinc-700 dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500 px-4 py-3 text-sm outline-none focus:ring-2 focus:ring-[#25D366] resize-none"
                />
                {attachment && (
                  <div className="flex items-center gap-2 rounded-lg border border-zinc-200 dark:border-zinc-700 bg-zinc-50 dark:bg-zinc-900 px-3 py-2 text-xs">
                    <svg className="w-3.5 h-3.5 shrink-0 text-zinc-500 dark:text-zinc-400" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                      {attachment.type.startsWith("image/") ? (
                        <>
                          <rect x="3" y="3" width="18" height="18" rx="2" />
                          <circle cx="9" cy="9" r="2" />
                          <path d="m21 15-3.09-3.09a2 2 0 0 0-2.83 0L6 21" />
                        </>
                      ) : (
                        <path d="m21.44 11.05-9.19 9.19a6 6 0 0 1-8.49-8.49l8.57-8.57A4 4 0 1 1 18 8.84l-8.59 8.57a2 2 0 0 1-2.83-2.83l8.49-8.48" />
                      )}
                    </svg>
                    <span className="truncate font-medium dark:text-zinc-200">{attachment.name}</span>
                    <span className="text-zinc-400 shrink-0">
                      {(attachment.size / 1024 / 1024).toFixed(1)} MB
                    </span>
                    <button
                      type="button"
                      onClick={() => pickAttachment(null)}
                      className="ml-auto text-zinc-400 hover:text-red-500"
                      aria-label={t.removeAttachment}
                    >
                      ✕
                    </button>
                  </div>
                )}
                {sendError && <p className="text-xs text-red-600 dark:text-red-400">{sendError}</p>}
                <div className="flex items-center justify-end gap-2">
                  <input
                    ref={attachmentInputRef}
                    type="file"
                    accept="image/jpeg,image/png,image/webp,application/pdf,.pdf,.txt,.csv,.doc,.docx,.xls,.xlsx"
                    className="hidden"
                    onChange={(e) => pickAttachment(e.target.files?.[0] ?? null)}
                  />
                  {!notWhatsappThread && (
                    <button
                      type="button"
                      onClick={() => attachmentInputRef.current?.click()}
                      disabled={sending}
                      title={t.attachHint} aria-label={t.attachHint}
                      className="border border-zinc-200 dark:border-zinc-700 text-zinc-500 dark:text-zinc-400 px-3 py-2 rounded-lg hover:border-[#25D366] hover:text-green-700 dark:hover:text-[#25D366] transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] disabled:opacity-50"
                    >
                      <svg className="w-4 h-4" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                        <path d="m21.44 11.05-9.19 9.19a6 6 0 0 1-8.49-8.49l8.57-8.57A4 4 0 1 1 18 8.84l-8.59 8.57a2 2 0 0 1-2.83-2.83l8.49-8.48" />
                      </svg>
                    </button>
                  )}
                  <button
                    type="submit"
                    disabled={sending || (!reply.trim() && !attachment)}
                    className="bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors disabled:opacity-50"
                  >
                    {sending ? t.sendingLabel : attachment ? t.sendAttachment : t.sendReply}
                  </button>
                </div>
              </form>
            </>
          )}
        </div>
      </div>

      {showComposer && (
        <AnnouncementComposer
          botId={id}
          recipients={sortedConversations
            // Announcements are WhatsApp templates — other channels' threads can't receive them
            // (the backend skips them too; hiding them here avoids confusing selections).
            .filter(isWhatsapp)
            .map((c) => ({
              id: c.id,
              label: conversationLabel(c),
              optedOut: Boolean(c.marketingOptOut),
              ownerThread: Boolean(c.ownerThread),
            }))}
          onClose={() => setShowComposer(false)}
          onSent={handleAnnouncementSent}
        />
      )}
    </div>
  );
}
