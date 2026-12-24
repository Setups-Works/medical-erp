"use client";

import { motion } from "motion/react";
import { useId } from "react";
import { cn } from "@/lib/cn";

/** A row of choices with a pill that slides to the chosen one. */
export function Segmented<T extends string>({ label, options, value, onChange, className }: {
  label: string;
  options: readonly { value: T; label: string }[];
  value: T;
  onChange: (value: T) => void;
  className?: string;
}) {
  const id = useId();
  return (
    <div role="group" aria-label={label} className={cn("flex w-fit max-w-full flex-wrap gap-1 rounded-[26px] bg-soft-2 p-1", className)}>
      {options.map((o) => (
        <button key={o.value} type="button" aria-pressed={value === o.value} onClick={() => onChange(o.value)}
          className={cn("relative min-h-10 rounded-full px-4 text-[15px] font-medium transition-colors", value === o.value ? "text-paper" : "text-ink-2 hover:text-ink")}>
          {value === o.value && <motion.span layoutId={id} className="absolute inset-0 rounded-full bg-green" transition={{ type: "spring", stiffness: 420, damping: 36 }} />}
          <span className="relative">{o.label}</span>
        </button>
      ))}
    </div>
  );
}
