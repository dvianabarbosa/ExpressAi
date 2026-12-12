import { formatChatText } from "@/lib/chat-format";

/** An assistant reply with its **bold** / *bold* / # heading markers rendered, not printed. */
export default function ChatText({ content }: { content: string }) {
  return (
    <>
      {formatChatText(content).map((segment, i) =>
        segment.bold ? (
          <strong key={i} className="font-semibold">
            {segment.text}
          </strong>
        ) : (
          segment.text
        ),
      )}
    </>
  );
}
