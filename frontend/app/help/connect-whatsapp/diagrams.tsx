export type ScreenLabels = {
  caption: string;
  screens: Array<{ title: string; rows: string[] }>;
};

/** One stylised Meta dialog: title bar, a few content rows, a primary button. */
function Screen({ index, title, rows }: { index: number; title: string; rows: string[] }) {
  return (
    <figure className="flex flex-col items-center">
      <svg
        viewBox="0 0 160 120"
        className="w-full max-w-[160px] h-auto"
        role="img"
        aria-label={title}
      >
        <rect x="0.5" y="0.5" width="159" height="119" rx="8" fill="#fff" stroke="#d4d4d8" />
        <rect x="0.5" y="0.5" width="159" height="22" rx="8" fill="#f4f4f5" stroke="#d4d4d8" />
        <circle cx="12" cy="11.5" r="3" fill="#d4d4d8" />
        <rect x="22" y="8" width="60" height="7" rx="3.5" fill="#a1a1aa" />
        {rows.map((_, i) => (
          <rect
            key={i}
            x="14"
            y={36 + i * 16}
            width={i % 2 === 0 ? 100 : 76}
            height="8"
            rx="4"
            fill="#e4e4e7"
          />
        ))}
        <rect x="14" y="94" width="60" height="14" rx="7" fill="#25D366" />
      </svg>
      <figcaption className="mt-3 text-center">
        <span className="block text-xs font-semibold text-zinc-900">
          {index}. {title}
        </span>
        <span className="block mt-1 text-xs text-zinc-500 leading-snug">{rows.join(" · ")}</span>
      </figcaption>
    </figure>
  );
}

export function MetaScreens({ labels }: { labels: ScreenLabels }) {
  return (
    <div className="mt-6">
      <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-5 gap-6">
        {labels.screens.map((s, i) => (
          <Screen key={s.title} index={i + 1} title={s.title} rows={s.rows} />
        ))}
      </div>
      <p className="mt-6 text-sm text-zinc-500">{labels.caption}</p>
    </div>
  );
}
