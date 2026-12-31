"use client";

import { useEffect, useId, useRef } from "react";
import type { PetGlassesId, PetHairId } from "@/lib/assistant-pets";

/**
 * The ExpressAi assistant: a Signal Green blob that is also a chat bubble (the tail
 * at its lower left), drawn from the owner's sketch. Its eyes follow a fine pointer,
 * it blinks and floats; all of that stops under prefers-reduced-motion except the
 * eye-follow, which only ever moves in response to the visitor.
 *
 * It may wear hair (with its own colour) and glasses (spec assistant-appearance). Every option
 * keeps both eyes visible: hair stays above y≈60 or outside the eyes, lenses are clear, and the
 * glasses sit beside `.mascot-eyes`, never inside it, so a blink does not squash them.
 */

// Eye centres in viewBox units, and how far a pupil may travel from its centre.
const EYES = [
  { cx: 92, cy: 92, r: 19 },
  { cx: 150, cy: 89, r: 21 },
] as const;
const PUPIL_TRAVEL = 6;

// Every pet has the same fixed headroom above the head, so a pet with hair and a pet without draw
// the body at the same size and position. The tallest layer, the bun, tops out at about y -32.
const VIEW_TOP = -34;
const VIEW_W = 240;
const VIEW_H = 266;

const BODY =
  "M118 14C160 10 205 28 218 64C232 100 226 140 204 166C180 194 140 204 104 198" +
  "C86 202 62 210 40 212C54 200 60 186 56 172C30 150 20 110 30 78C42 40 78 18 118 14Z";

// Long hair: one shape behind the body (the part above the head plus a lock down each side, ending
// above the bubble tail), and a fringe over the body that stops above the eyes.
const LONG_BACK =
  "M16 172C6 140 8 96 22 66C34 22 80 -16 124 -14C172 -16 218 18 228 62C240 98 238 142 228 172" +
  "C222 186 202 184 200 172L196 120L52 120L44 172C42 186 22 186 16 172Z";
const FRINGE_FILL =
  "M0 -10H240V64C214 54 196 46 172 50C150 54 138 40 122 36C100 40 84 56 62 52C40 54 20 58 0 64Z";
const FRINGE_EDGE =
  "M20 62C40 54 50 54 62 52C84 56 100 40 122 36C138 40 150 54 172 50C196 46 214 54 232 64";

// Bun: a ball on top of the head, joined to it by a short cap.
const BUN = { cx: 122, cy: -6, r: 26 } as const;
const CAP_FILL = "M0 -10H240V44C184 34 154 30 122 30C90 30 60 34 0 44Z";
const CAP_EDGE = "M20 44C60 34 90 30 122 30C154 30 184 34 224 44";

// Curly hair: two rows of curls over the top of the head, all above y≈58.
const CURLS = [
  { cx: 46, cy: 44, r: 14 },
  { cx: 62, cy: 26, r: 17 },
  { cx: 92, cy: 12, r: 18 },
  { cx: 124, cy: 6, r: 18 },
  { cx: 156, cy: 12, r: 18 },
  { cx: 186, cy: 26, r: 17 },
  { cx: 204, cy: 44, r: 14 },
  { cx: 76, cy: 44, r: 14 },
  { cx: 108, cy: 40, r: 15 },
  { cx: 140, cy: 40, r: 15 },
  { cx: 172, cy: 44, r: 14 },
] as const;

/** Body fill plus the two ink colours drawn on it (pupils, and nose + smile). */
export type MascotPalette = { body: string; pupil: string; mouth: string };

/** Hair paint: the fill, and the outline that keeps it visible against the body. */
export type MascotHairColor = { fill: string; edge: string };

export const SIGNAL_PALETTE: MascotPalette = { body: "#25D366", pupil: "#052e16", mouth: "#052e16" };

export default function AssistantMascot({
  className,
  title,
  palette = SIGNAL_PALETTE,
  hair,
  hairColor,
  glasses,
  santaHat = false,
  still = false,
  walking = false,
}: {
  className?: string;
  /** Accessible name; omit when the mascot is purely decorative. */
  title?: string;
  palette?: MascotPalette;
  /** Hair is drawn only with its colour; the two go together, as in the stored look. */
  hair?: PetHairId;
  hairColor?: MascotHairColor;
  /** Clear-lens frames, drawn in `palette.mouth` (the ink already chosen to contrast the body). */
  glasses?: PetGlassesId;
  /** Seasonal, landing page only (see components/landing/Christmas.tsx). Not part of the stored look. */
  santaHat?: boolean;
  /** No eye-follow: for small, repeated pets (dashboard lists) where a row of eyes tracking the
   *  pointer would be noise. Float and blink come from CSS, see `.pet-live` in globals.css. */
  still?: boolean;
  /** Little feet that step, while the pet crosses the page (see `.mascot-foot` in globals.css). */
  walking?: boolean;
}) {
  const svgRef = useRef<SVGSVGElement>(null);
  const pupilRefs = useRef<(SVGGElement | null)[]>([]);
  const clipId = `mascot-body-${useId().replace(/:/g, "")}`;

  useEffect(() => {
    const svg = svgRef.current;
    if (still || !svg || !window.matchMedia("(pointer: fine)").matches) return;

    let frame = 0;
    let px = 0;
    let py = 0;

    const draw = () => {
      frame = 0;
      const box = svg.getBoundingClientRect();
      if (box.width === 0 || box.height === 0) return;
      // The viewBox is fitted into the box (meet), centred: this is exact for a width-sized pet
      // (the box has the viewBox's shape) and for a square avatar box alike.
      const scale = Math.min(box.width / VIEW_W, box.height / VIEW_H);
      const left = box.left + (box.width - VIEW_W * scale) / 2;
      const top = box.top + (box.height - VIEW_H * scale) / 2;
      EYES.forEach((eye, i) => {
        const g = pupilRefs.current[i];
        if (!g) return;
        const ex = left + eye.cx * scale;
        const ey = top + (eye.cy - VIEW_TOP) * scale;
        const dx = px - ex;
        const dy = py - ey;
        const dist = Math.hypot(dx, dy);
        // Ease in over the first ~200px so a pointer resting on the face doesn't make it cross-eyed.
        const reach = Math.min(1, dist / 200) * PUPIL_TRAVEL;
        const k = dist === 0 ? 0 : reach / dist;
        g.setAttribute("transform", `translate(${(dx * k).toFixed(2)} ${(dy * k).toFixed(2)})`);
      });
    };

    const onMove = (e: PointerEvent) => {
      px = e.clientX;
      py = e.clientY;
      if (!frame) frame = requestAnimationFrame(draw);
    };

    window.addEventListener("pointermove", onMove, { passive: true });
    return () => {
      window.removeEventListener("pointermove", onMove);
      if (frame) cancelAnimationFrame(frame);
    };
  }, [still]);

  const hairOn = hair && hairColor ? { hair, ...hairColor } : null;
  const lens = { stroke: palette.mouth, strokeWidth: 6, fill: "none", strokeLinecap: "round" as const, strokeLinejoin: "round" as const };

  return (
    <svg
      ref={svgRef}
      viewBox={`0 ${VIEW_TOP} ${VIEW_W} ${VIEW_H}`}
      className={className}
      role={title ? "img" : undefined}
      aria-hidden={title ? undefined : true}
      aria-label={title}
    >
      <defs>
        <clipPath id={clipId}>
          <path d={BODY} />
        </clipPath>
      </defs>
      <ellipse className="mascot-shadow" cx="128" cy="224" rx="74" ry="6" fill="#18181b" opacity="0.07" />
      {walking &&
        [92, 158].map((x) => (
          <ellipse key={x} className="mascot-foot" cx={x} cy="212" rx="26" ry="16" fill={palette.body} stroke={palette.mouth} strokeWidth="4" />
        ))}
      <g className="mascot-body">
        {hairOn?.hair === "long" && (
          <path d={LONG_BACK} fill={hairOn.fill} stroke={hairOn.edge} strokeWidth="3" strokeLinejoin="round" />
        )}
        <path d={BODY} fill={palette.body} className="transition-[fill] duration-300" />
        {hairOn?.hair === "long" && (
          <g clipPath={`url(#${clipId})`}>
            <path d={FRINGE_FILL} fill={hairOn.fill} />
            <path d={FRINGE_EDGE} fill="none" stroke={hairOn.edge} strokeWidth="3" strokeLinecap="round" strokeLinejoin="round" />
          </g>
        )}
        {hairOn?.hair === "curly" && (
          <>
            {/* Outline pass first, then fills, so the curls read as one outlined cloud. */}
            {CURLS.map((c, i) => (
              <circle key={`o${i}`} cx={c.cx} cy={c.cy} r={c.r} fill={hairOn.edge} stroke={hairOn.edge} strokeWidth="6" />
            ))}
            {CURLS.map((c, i) => (
              <circle key={`f${i}`} cx={c.cx} cy={c.cy} r={c.r} fill={hairOn.fill} />
            ))}
          </>
        )}
        {hairOn?.hair === "bun" && (
          <>
            <circle cx={BUN.cx} cy={BUN.cy} r={BUN.r} fill={hairOn.fill} stroke={hairOn.edge} strokeWidth="3" />
            <g clipPath={`url(#${clipId})`}>
              <path d={CAP_FILL} fill={hairOn.fill} />
              <path d={CAP_EDGE} fill="none" stroke={hairOn.edge} strokeWidth="3" strokeLinecap="round" />
            </g>
          </>
        )}
        <g className="mascot-eyes">
          {EYES.map((eye, i) => (
            <g key={i}>
              <circle cx={eye.cx} cy={eye.cy} r={eye.r} fill="#ffffff" />
              <g ref={(el) => { pupilRefs.current[i] = el; }}>
                <circle cx={eye.cx} cy={eye.cy + 1} r={eye.r * 0.44} fill={palette.pupil} />
                <circle cx={eye.cx + 3} cy={eye.cy - 3} r={2.6} fill="#ffffff" />
              </g>
            </g>
          ))}
        </g>
        <circle cx="123" cy="118" r="3.2" fill={palette.mouth} />
        <path
          d="M90 134C104 160 140 162 157 130"
          fill="none"
          stroke={palette.mouth}
          strokeWidth="7"
          strokeLinecap="round"
        />
        <path d="M157 130L163 126" stroke={palette.mouth} strokeWidth="6" strokeLinecap="round" />
        {glasses === "round" && (
          <g {...lens}>
            <circle cx="92" cy="92" r="25" />
            <circle cx="150" cy="89" r="27" />
            <path d="M116 88Q120 84 124 86M67 90L42 84M177 88L204 82" />
          </g>
        )}
        {glasses === "square" && (
          <g {...lens}>
            <rect x="66" y="66" width="52" height="52" rx="11" />
            <rect x="122" y="62" width="56" height="54" rx="11" />
            <path d="M118 86H122M66 88L42 84M178 88L204 84" />
          </g>
        )}
        {santaHat && (
          <g transform="translate(0 4)" strokeLinecap="round" strokeLinejoin="round">
            <path d="M176 28C172 -4 148 -30 112 -30C80 -30 54 -16 42 6C56 0 66 2 72 12L68 34Z" fill="#dc2626" />
            <path d="M72 12C80 0 92 -8 108 -10" fill="none" stroke="#991b1b" strokeWidth="4" />
            <path d="M64 36Q122 14 182 32" fill="none" stroke="#cbd5e1" strokeWidth="25" />
            <path d="M64 36Q122 14 182 32" fill="none" stroke="#ffffff" strokeWidth="21" />
            <circle cx="40" cy="10" r="13" fill="#ffffff" stroke="#cbd5e1" strokeWidth="2" />
          </g>
        )}
      </g>
    </svg>
  );
}
