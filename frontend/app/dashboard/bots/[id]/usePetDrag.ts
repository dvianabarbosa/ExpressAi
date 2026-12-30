"use client";

import { useEffect, useRef, useState } from "react";
import type { Channel } from "./channel-connect";

/** Touch has to hold the pet this long, so a swipe that starts on it is not taken for a drag. */
const HOLD_MS = 300;
/** A mouse has to move this far, so a plain click on the pet does nothing. */
const SLOP_PX = 6;
/** The channel cards usually sit below the fold: dragging near an edge scrolls the page. */
const EDGE_PX = 90;
const SCROLL_STEP_PX = 14;

/** Where the pet can be dropped: a channel card, or the phone that links the owner's WhatsApp. */
export type DropTarget = Channel | "PHONE";

export type PetDrag = { x: number; y: number; over: DropTarget | null };

function targetAt(x: number, y: number): DropTarget | null {
  const zone = document.elementFromPoint(x, y)?.closest<HTMLElement>("[data-drop-channel]");
  return (zone?.dataset.dropChannel as DropTarget | undefined) ?? null;
}

/**
 * Dragging the pet onto a channel card or the phone, with pointer events so it works with touch.
 * Only elements carrying data-drop-channel accept a drop; anywhere else does nothing. It is an
 * extra path: everything that accepts a drop keeps its own button.
 */
export function usePetDrag(onDrop: (target: DropTarget) => void) {
  const [drag, setDrag] = useState<PetDrag | null>(null);
  const cleanup = useRef<(() => void) | null>(null);

  useEffect(() => () => cleanup.current?.(), []);

  function onPointerDown(down: React.PointerEvent<HTMLElement>) {
    if (down.button !== 0 || cleanup.current) return;
    const touch = down.pointerType === "touch";
    const from = { x: down.clientX, y: down.clientY };
    let at = from;
    let started = false;
    let frame = 0;

    const show = () => setDrag({ ...at, over: targetAt(at.x, at.y) });
    const scroll = () => {
      const step =
        at.y < EDGE_PX ? -SCROLL_STEP_PX : at.y > window.innerHeight - EDGE_PX ? SCROLL_STEP_PX : 0;
      if (step) {
        window.scrollBy(0, step);
        show();
      }
      frame = requestAnimationFrame(scroll);
    };
    const begin = () => {
      started = true;
      show();
      frame = requestAnimationFrame(scroll);
    };
    const hold = touch ? window.setTimeout(begin, HOLD_MS) : 0;

    const stop = () => {
      window.clearTimeout(hold);
      cancelAnimationFrame(frame);
      window.removeEventListener("pointermove", move);
      window.removeEventListener("pointerup", up);
      window.removeEventListener("pointercancel", stop);
      window.removeEventListener("keydown", key);
      cleanup.current = null;
      setDrag(null);
    };
    const move = (e: PointerEvent) => {
      if (e.pointerId !== down.pointerId) return;
      at = { x: e.clientX, y: e.clientY };
      if (started) {
        show();
        return;
      }
      if (Math.hypot(at.x - from.x, at.y - from.y) < SLOP_PX) return;
      if (touch) stop();
      else begin();
    };
    const up = (e: PointerEvent) => {
      if (e.pointerId !== down.pointerId) return;
      const target = started ? targetAt(e.clientX, e.clientY) : null;
      stop();
      if (target) onDrop(target);
    };
    const key = (e: KeyboardEvent) => {
      if (e.key === "Escape") stop();
    };

    window.addEventListener("pointermove", move);
    window.addEventListener("pointerup", up);
    window.addEventListener("pointercancel", stop);
    window.addEventListener("keydown", key);
    cleanup.current = stop;
  }

  return { drag, onPointerDown };
}
