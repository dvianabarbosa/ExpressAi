"use client";

import { useEffect, useState } from "react";

/** Midnight in Spain as 1 January 2027 starts. After it nothing here draws: the file can be deleted. */
const CHRISTMAS_ENDS = Date.parse("2027-01-01T00:00:00+01:00");

/** Read in the browser, because the landing is prerendered and would freeze the build's date. */
export function useChristmas(): boolean {
  const [on, setOn] = useState(false);
  useEffect(() => {
    const check = () => setOn(Date.now() < CHRISTMAS_ENDS);
    const start = setTimeout(check, 0);
    // Polled, so a page left open (or a laptop asleep) over midnight drops the decoration too.
    const timer = setInterval(check, 30_000);
    return () => {
      clearTimeout(start);
      clearInterval(timer);
    };
  }, []);
  return on;
}

// Left (%), size (px), seconds to fall, and how far into the fall it starts (%), which is also
// where it rests under prefers-reduced-motion.
const FLAKES = [
  [3, 6, 7.5, 20], [10, 4, 9, 65], [17, 7, 8, 42], [24, 5, 10, 88], [31, 4, 7, 10],
  [38, 6, 9.5, 55], [46, 5, 8.5, 30], [54, 7, 10, 75], [61, 4, 7.5, 5], [68, 6, 9, 48],
  [75, 5, 8, 92], [82, 7, 9.5, 26], [89, 4, 7, 60], [96, 6, 8.5, 80],
] as const;

/** Snow over the landing's main pet. Pale blue, since white would not show on the white page. */
export function Snow() {
  return (
    <div className="pointer-events-none absolute -inset-x-[25%] inset-y-0 overflow-hidden" aria-hidden="true">
      {FLAKES.map(([left, size, seconds, at]) => (
        <span
          key={left}
          className="snow-fall absolute inset-y-0"
          style={{
            left: `${left}%`,
            transform: `translateY(${at}%)`,
            animationDuration: `${seconds}s`,
            animationDelay: `${(-seconds * at) / 100}s`,
          }}
        >
          <span className="block rounded-full bg-sky-200" style={{ width: size, height: size }} />
        </span>
      ))}
    </div>
  );
}
