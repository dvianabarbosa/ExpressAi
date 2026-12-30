"use client";

import { useSyncExternalStore } from "react";

const never = () => () => {};

/**
 * This year, for footers of prerendered pages. Their HTML keeps the year of the build, so from
 * 1 January it differs from the browser's: the new key replaces that text once hydrated, and
 * suppressHydrationWarning accepts the difference until then.
 */
export default function CurrentYear() {
  const hydrated = useSyncExternalStore(never, () => true, () => false);
  return (
    <span key={hydrated ? "browser" : "build"} suppressHydrationWarning>
      {new Date().getFullYear()}
    </span>
  );
}
