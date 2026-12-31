"use client";

import { useRef, useState } from "react";

const STEP_MS = 170;
const STEP_PX = 30;
const MAX_STEPS = 8;
const JUMP_MS = 900;
/** How far above its path the pet rises, and its size once inside the phone. */
const JUMP_PX = 110;
const INSIDE = 0.8;

type Frame = { x: number; y: number; turn?: number; sx?: number; sy?: number; ms: number; easing?: string };

/** The walk to the phone's edge (or above it, when the phone sits below) and the jump into it. */
function path(pet: DOMRect, phone: DOMRect): Frame[] {
  const x = phone.x + phone.width / 2 - (pet.x + pet.width / 2);
  const y = phone.y + phone.height / 2 - (pet.y + pet.height / 2);
  const beside = phone.left >= pet.right;
  const walk = beside ? Math.max(0, phone.left - pet.right - 12) : x;
  const steps = Math.min(MAX_STEPS, Math.max(4, Math.round(Math.abs(walk) / STEP_PX)));

  const frames: Frame[] = [{ x: 0, y: 0, ms: 0 }];
  for (let i = 1; i <= steps; i++) {
    const side = i % 2 ? 1 : -1;
    frames.push({ x: (walk * (i - 0.5)) / steps, y: -9, turn: 7 * side, ms: STEP_MS / 2, easing: "ease-in" });
    frames.push({ x: (walk * i) / steps, y: 0, ms: STEP_MS / 2, easing: "ease-out" });
  }
  frames.push(
    { x: walk, y: 8, sx: 1.14, sy: 0.8, ms: JUMP_MS * 0.2 },
    { x: (walk + x) / 2, y: Math.min(0, y) - JUMP_PX, turn: beside ? 10 : 0, sx: 0.94, sy: 1.08, ms: JUMP_MS * 0.35, easing: "ease-in" },
    { x, y, sx: INSIDE, sy: INSIDE, ms: JUMP_MS * 0.25, easing: "ease-out" },
    { x, y: y + 6, sx: INSIDE * 1.15, sy: INSIDE * 0.82, ms: JUMP_MS * 0.08 },
    { x, y, sx: INSIDE, sy: INSIDE, ms: JUMP_MS * 0.12 },
  );
  return frames;
}

function play(pet: HTMLElement, phone: HTMLElement): Animation {
  const frames = path(pet.getBoundingClientRect(), phone.getBoundingClientRect());
  const total = frames.reduce((sum, f) => sum + f.ms, 0);
  let at = 0;
  return pet.animate(
    frames.map(({ x, y, turn = 0, sx = 1, sy = 1, ms, easing = "linear" }) => ({
      offset: Math.min(1, (at += ms) / total),
      transform: `translate(${x}px, ${y}px) rotate(${turn}deg) scale(${sx}, ${sy})`,
      easing,
    })),
    { duration: total, fill: "forwards" },
  );
}

/**
 * The pet walks to the phone and jumps in while `work` runs, so the real message is on its way
 * when it lands. `work` gets a promise of the landing, to hold back a change of screen; `jumping`
 * holds until both are over. If `work` resolves to false the pet walks back out. Under reduced motion only `work` runs.
 */
export function usePetJump() {
  const pet = useRef<HTMLButtonElement>(null);
  const phone = useRef<HTMLDivElement>(null);
  const [jumping, setJumping] = useState(false);
  const running = useRef(false);

  async function jump(work: (landed: Promise<unknown>) => Promise<boolean>) {
    if (running.current) return;
    running.current = true;
    const still = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    let trip: Animation | null = null;
    try {
      // Only decoration: whatever happens to it, the request runs and its answer counts.
      if (!still && pet.current && phone.current) {
        trip = play(pet.current, phone.current);
        setJumping(true);
        // On a small screen the phone is below the pet: show where it is going.
        phone.current.scrollIntoView({ block: "nearest", behavior: "smooth" });
      }
    } catch {}
    try {
      const landed = trip ? trip.finished.catch(() => {}) : Promise.resolve();
      const [arrived] = await Promise.all([work(landed), landed]);
      if (!arrived) {
        if (trip) {
          trip.reverse();
          await trip.finished.catch(() => {});
          trip.cancel();
        }
        // The pressed button was disabled meanwhile, which can lose the keyboard's place.
        if (document.activeElement === document.body) pet.current?.focus({ preventScroll: true });
      }
    } finally {
      running.current = false;
      setJumping(false);
    }
  }

  return { pet, phone, jumping, jump };
}
