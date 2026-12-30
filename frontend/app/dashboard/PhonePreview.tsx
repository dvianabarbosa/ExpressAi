/** A drawing of a WhatsApp chat with ExpressAi. Always beside the same steps in text, so it is
 *  hidden from screen readers. Give it `drop` while the pet can be dropped on it. */
export default function PhonePreview({
  label,
  face,
  drop,
  ring = "",
  footer,
  children,
}: {
  label: string;
  /** The assistant's face once it has moved in; without it, an empty place. */
  face?: React.ReactNode;
  drop?: string | null;
  ring?: string;
  footer?: React.ReactNode;
  children?: React.ReactNode;
}) {
  return (
    <div
      data-drop-channel={drop ? "PHONE" : undefined}
      aria-hidden="true"
      className={`mx-auto flex h-80 w-56 shrink-0 flex-col overflow-hidden rounded-[1.75rem] border-4 border-zinc-300 bg-zinc-50 dark:border-zinc-700 dark:bg-zinc-950 ${ring}`}
    >
      <div className="flex items-center gap-2 border-b border-zinc-200 bg-white px-3 py-2 dark:border-zinc-800 dark:bg-zinc-900">
        {face ?? <span className="h-7 w-7 rounded-full border border-dashed border-zinc-300 dark:border-zinc-600" />}
        <span className="text-xs font-semibold text-zinc-800 dark:text-zinc-100">ExpressAi</span>
        <span className="ml-auto text-[11px] text-zinc-500 dark:text-zinc-400">{label}</span>
      </div>
      <div className="flex min-h-0 flex-1 flex-col justify-end gap-2 p-3">
        {drop ? (
          <div className="flex flex-1 items-center justify-center rounded-2xl border-2 border-dashed border-zinc-300 text-sm font-medium text-zinc-500 dark:border-zinc-700 dark:text-zinc-400">
            {drop}
          </div>
        ) : (
          children
        )}
      </div>
      {footer}
    </div>
  );
}

export function PhoneBubble({ children }: { children: React.ReactNode }) {
  return (
    <p className="max-w-[90%] self-start rounded-2xl rounded-bl-sm border border-zinc-200 bg-white px-3 py-2 text-xs text-zinc-800 dark:border-zinc-700 dark:bg-zinc-800 dark:text-zinc-100">
      {children}
    </p>
  );
}
