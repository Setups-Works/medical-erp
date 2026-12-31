import Link from "next/link";
import { notes } from "@/content/legal";
import { cn } from "@/lib/cn";

/** A short disclaimer under a section, with the way to the full one. Texts live in content/legal.ts. */
export function Note({ of, className }: { of: keyof typeof notes; className?: string }) {
  return <p className={cn("mt-5 max-w-[92ch] text-[14.5px] leading-[1.5] text-ink-3", className)}>{notes[of]} <Link href="/legal/disclaimer/" className="underline underline-offset-3 hover:text-ink">Disclaimer</Link></p>;
}
