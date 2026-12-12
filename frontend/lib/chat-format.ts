// Assistant replies are written with light Markdown/WhatsApp emphasis ("**Semana pasada:**",
// "*Total*", "## Resumen"). The chat bubbles show plain text, so this turns those markers into
// bold segments instead of printing the asterisks. Nothing else is interpreted: no links, no
// HTML, so a reply can never inject markup.

export type ChatSegment = { text: string; bold: boolean };

// **x** or __x__ (Markdown), or *x* (WhatsApp) when the asterisks hug non-space text,
// so "2 * 3 * 4" and a lone "*" stay as they are.
const EMPHASIS = /\*\*(?=\S)([\s\S]*?\S)\*\*|__(?=\S)([\s\S]*?\S)__|(?<![\w*])\*(?=[^\s*])([^*\n]*?[^\s*])\*(?![\w*])/g;

const HEADING = /^[ \t]{0,3}#{1,6}[ \t]+(.+?)[ \t#]*$/;

export function formatChatText(content: string): ChatSegment[] {
  const segments: ChatSegment[] = [];
  const push = (text: string, bold: boolean) => {
    if (!text) return;
    const last = segments[segments.length - 1];
    if (last && last.bold === bold) last.text += text;
    else segments.push({ text, bold });
  };

  const lines = content.split("\n");
  lines.forEach((line, i) => {
    const heading = HEADING.exec(line);
    if (heading) {
      // A heading line is bold as a whole; inner markers are dropped.
      push(heading[1].replace(/\*\*|__|\*/g, ""), true);
    } else {
      let cursor = 0;
      for (const match of line.matchAll(EMPHASIS)) {
        push(line.slice(cursor, match.index), false);
        push(match[1] ?? match[2] ?? match[3], true);
        cursor = match.index! + match[0].length;
      }
      push(line.slice(cursor), false);
    }
    if (i < lines.length - 1) push("\n", false);
  });
  return segments;
}
