import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured, backendUnavailable } from "@/lib/backend";
import type { BackendConversation, ConversationRow } from "@/lib/conversation-row";

export async function GET(req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  if (!backendIsConfigured()) {
    return backendUnavailable();
  }

  const { id } = await params;

  try {
    const res = await backendFetch(`/api/bots/${id}/conversations`, undefined, session.user.email);
    if (!res.ok) {
      return NextResponse.json(
        { error: (await res.text()) || "Failed to load conversations" },
        { status: res.status },
      );
    }

    const conversations = await res.json();
    return NextResponse.json(
      Array.isArray(conversations)
        ? conversations.map((conversation: BackendConversation): ConversationRow => ({
            id: conversation.id,
            whatsappJid: conversation.whatsappJid,
            displayPhone: conversation.displayPhone ?? null,
            _count: { messages: conversation.messageCount },
            messages: conversation.lastMessageContent
              ? [{
                  id: conversation.id,
                  role: conversation.lastMessageRole || "USER",
                  content: conversation.lastMessageContent,
                  createdAt: conversation.lastMessageCreatedAt || conversation.updatedAt,
                  manualReply: conversation.lastMessageManualReply,
                }]
              : [],
            updatedAt: conversation.updatedAt,
            lastMessageContent: conversation.lastMessageContent,
            lastMessageRole: conversation.lastMessageRole,
            lastMessageManualReply: conversation.lastMessageManualReply,
            lastMessageCreatedAt: conversation.lastMessageCreatedAt,
            botPaused: Boolean(conversation.botPaused),
            botPausedAt: conversation.botPausedAt ?? null,
            pausedByContact: Boolean(conversation.pausedByContact),
            marketingOptOut: Boolean(conversation.marketingOptOut),
            supervisorNote: conversation.supervisorNote ?? null,
            flagReason: conversation.flagReason ?? null,
            referralCode: conversation.referralCode ?? null,
            completedOrderCount: conversation.completedOrderCount ?? 0,
            firstTimeBuyer: conversation.firstTimeBuyer ?? true,
            channel: conversation.channel ?? "WHATSAPP",
            externalUsername: conversation.externalUsername ?? null,
            contactName: conversation.contactName ?? null,
            unread: Boolean(conversation.unread),
            ownerThread: Boolean(conversation.ownerThread),
            customerMemory: conversation.customerMemory ?? [],
          }))
        : [],
    );
  } catch {
    return backendUnavailable();
  }
}

export async function DELETE(req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  if (!backendIsConfigured()) {
    return backendUnavailable();
  }

  const { id } = await params;

  try {
    const res = await backendFetch(
      `/api/bots/${id}/conversations`,
      { method: "DELETE" },
      session.user.email,
    );
    if (!res.ok) {
      return NextResponse.json(
        { error: (await res.text()) || "Failed to clear conversations" },
        { status: res.status },
      );
    }
    return NextResponse.json({ success: true });
  } catch {
    return backendUnavailable();
  }
}
