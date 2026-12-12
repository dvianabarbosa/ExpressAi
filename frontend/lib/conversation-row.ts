/** One row of a bot's conversation list — the shape `/api/bots/[id]/conversations` hands the
 *  dashboard. Declared once so the proxy that rebuilds each row and the page that renders it
 *  cannot drift (the `ownerThread` flag was silently dropped by the proxy once — PR #120). */

export type DeliveryStatus = "SENT" | "DELIVERED" | "READ" | "FAILED";

export interface ConversationMessage {
  id: string;
  role: string;
  content: string;
  createdAt: string;
  manualReply?: boolean;
  deliveryStatus?: DeliveryStatus;
  failureReason?: string | null;
  mediaType?: "IMAGE" | "DOCUMENT" | null;
  mediaMimeType?: string | null;
  mediaFilename?: string | null;
  // False when the attachment's bytes could not be archived — the bubble then only shows the
  // placeholder text, with no preview/download.
  mediaAvailable?: boolean;
}

/** One fact the bot remembers about this customer (spec 2026-09-07). */
export interface CustomerMemoryFact {
  key: string;
  value: string;
  updatedAt: string;
}

export interface ConversationRow {
  id: string;
  whatsappJid: string;
  displayPhone?: string | null;
  _count: { messages: number };
  messages: ConversationMessage[];
  updatedAt: string;
  lastMessageContent?: string | null;
  lastMessageRole?: string | null;
  lastMessageManualReply?: boolean;
  lastMessageCreatedAt?: string | null;
  botPaused?: boolean;
  botPausedAt?: string | null;
  /** The pause is because this number is a muted contact (spec 2026-09-09): shown as "Muted
   *  contact" instead of "Paused"; Resume also unmutes the contact. */
  pausedByContact?: boolean;
  marketingOptOut?: boolean;
  referralCode?: string | null;
  completedOrderCount?: number;
  firstTimeBuyer?: boolean;
  unread?: boolean;
  channel?: string | null;
  externalUsername?: string | null;
  contactName?: string | null;
  /** An OWNER_ADMIN thread whose number is no longer this bot's admin phone (unlinked). Listed so
   *  a pause it picked up is visible and resumable; a linked owner thread is never listed. Never
   *  an announcement recipient. */
  ownerThread?: boolean;
  customerMemory?: CustomerMemoryFact[];
  /** What the supervisor left on this conversation (assistant-supervisor). */
  supervisorNote?: string | null;
  flagReason?: string | null;
}

/** The backend's `ConversationResponse` as the proxy receives it. */
export interface BackendConversation {
  id: string;
  whatsappJid: string;
  displayPhone?: string | null;
  messageCount: number;
  lastMessageContent: string | null;
  lastMessageRole: string | null;
  lastMessageManualReply: boolean;
  lastMessageCreatedAt: string | null;
  botPaused?: boolean;
  botPausedAt?: string | null;
  pausedByContact?: boolean;
  marketingOptOut?: boolean;
  referralCode?: string | null;
  completedOrderCount?: number;
  firstTimeBuyer?: boolean;
  unread?: boolean;
  channel?: string | null;
  externalUsername?: string | null;
  contactName?: string | null;
  ownerThread?: boolean;
  customerMemory?: CustomerMemoryFact[];
  /** What the supervisor left on this conversation (assistant-supervisor). */
  supervisorNote?: string | null;
  flagReason?: string | null;
  updatedAt: string;
}
