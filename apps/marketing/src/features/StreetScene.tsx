"use client";

import { useInView, useReducedMotion } from "motion/react";
import { useRef } from "react";

/* Shops along the kerb: left edge, width, height, wall, awning. The middle one belongs to the visitor. */
const SHOPS = [
  { x: 0, w: 168, h: 168, wall: "var(--color-mint)", awn: "var(--color-green)", late: 0.5 },
  { x: 180, w: 196, h: 206, wall: "var(--color-paper)", awn: "var(--color-mint-2)", late: 0.3 },
  { x: 824, w: 196, h: 190, wall: "var(--color-paper)", awn: "var(--color-amber-pack)", late: 0.35 },
  { x: 1032, w: 168, h: 224, wall: "var(--color-mint-2)", awn: "var(--color-green-deep)", late: 0.55 },
];
const GROUND = 300;

function Awning({ x, w, y, color, step = 24 }: { x: number; w: number; y: number; color: string; step?: number }) {
  const n = Math.round(w / step);
  const s = w / n;
  return <>{Array.from({ length: n }, (_, i) => <path key={i} d={`M${x + i * s} ${y}h${s}v26a${s / 2} ${s / 2} 0 0 1 ${-s} 0z`} fill={i % 2 ? "var(--color-paper)" : color} stroke={color} strokeWidth={1.5} />)}</>;
}

function Shutter({ x, y, w, h, late }: { x: number; y: number; w: number; h: number; late: number }) {
  return (
    <g className="shutter" style={{ "--late": `${late}s` } as React.CSSProperties}>
      <rect x={x} y={y} width={w} height={h} fill="var(--color-line)" />
      {Array.from({ length: Math.floor(h / 9) }, (_, i) => <path key={i} d={`M${x} ${y + 9 * (i + 1)}h${w}`} stroke="var(--color-soft)" strokeWidth={1.5} />)}
    </g>
  );
}

/** A street of shops whose shutters roll up when it is seen. `name` is painted on the sign of the one in the middle. */
export function StreetScene({ name }: { name: string }) {
  const ref = useRef<SVGSVGElement>(null);
  const seen = useInView(ref, { once: true, amount: 0.5 });
  const still = useReducedMotion();
  const sign = name.trim() || "Your shop";
  const size = Math.min(40, 560 / Math.max(sign.length, 1));
  return (
    <svg ref={ref} aria-hidden viewBox="0 0 1200 312" preserveAspectRatio="xMidYMax slice" data-open={seen || !!still} className="street block h-[clamp(210px,24vw,290px)] w-full">
      {SHOPS.map((s) => {
        const top = GROUND - s.h;
        const door = { x: s.x + 16, y: top + 74, w: s.w - 32, h: s.h - 74 };
        return (
          <g key={s.x}>
            <rect x={s.x} y={top} width={s.w} height={s.h} rx={14} fill={s.wall} /><rect x={s.x} y={GROUND - 20} width={s.w} height={20} fill={s.wall} />
            <rect {...{ x: door.x, y: door.y, width: door.w, height: door.h }} fill="var(--color-amber-wash)" />
            {[0.36, 0.68].map((f) => <path key={f} d={`M${door.x} ${door.y + door.h * f}h${door.w}`} stroke="var(--color-amber)" strokeOpacity={0.35} strokeWidth={4} />)}
            {[0.36, 0.68].flatMap((f) => [0.12, 0.3, 0.52, 0.74].map((g, i) => <rect key={f + "-" + g} x={door.x + door.w * g} y={door.y + door.h * f - 16 - (i % 2) * 5} width={12} height={14 + (i % 2) * 5} rx={3} fill={i % 2 ? "var(--color-green)" : "var(--color-mint-2)"} />))}
            <Shutter x={door.x} y={door.y} w={door.w} h={door.h} late={s.late} />
            <Awning x={s.x + 6} w={s.w - 12} y={top + 34} color={s.awn} />
          </g>
        );
      })}

      <rect x={396} y={22} width={408} height={278} rx={18} fill="var(--color-green)" />
      <rect x={396} y={270} width={408} height={30} fill="var(--color-green)" />
      <text x={600} y={74} textAnchor="middle" dominantBaseline="middle" fill="var(--color-paper)" fontSize={size} fontWeight={600} letterSpacing="-0.02em">{sign}</text>
      <rect x={420} y={150} width={236} height={150} fill="var(--color-amber-wash)" />
      {[196, 244].map((y) => <path key={y} d={`M420 ${y}h236`} stroke="var(--color-amber)" strokeOpacity={0.35} strokeWidth={4} />)}
      {[196, 244].flatMap((y) => [434, 458, 488, 520, 546, 580, 606, 630].map((x, i) => <rect key={y + "-" + x} x={x} y={y - 20 - (i % 3) * 4} width={i % 3 === 1 ? 22 : 15} height={18 + (i % 3) * 4} rx={4} fill={["var(--color-green)", "var(--color-mint-2)", "var(--color-amber-pack)", "var(--color-paper)"][(i + (y === 244 ? 1 : 0)) % 4]} />))}
      <rect x={420} y={262} width={236} height={38} fill="var(--color-green-deep)" /><rect x={470} y={238} width={46} height={26} rx={4} fill="var(--color-ink)" /><rect x={474} y={242} width={38} height={18} rx={2} fill="var(--color-mint)" />
      <Shutter x={420} y={150} w={236} h={150} late={0} />
      <rect x={676} y={150} width={104} height={150} fill="var(--color-mint)" /><rect x={686} y={160} width={84} height={96} rx={4} fill="var(--color-paper)" /><circle cx={762} cy={272} r={5} fill="var(--color-green-deep)" />
      <path d="M720 190h16v14h14v16h-14v14h-16v-14h-14v-16h14z" fill="var(--color-green)" />
      <Awning x={404} w={392} y={112} color="var(--color-amber-pack)" step={33} />

      <rect x={0} y={GROUND} width={1200} height={12} fill="var(--color-green-deep)" />
    </svg>
  );
}
