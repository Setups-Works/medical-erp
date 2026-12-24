import Link from "next/link";
import { site } from "@/content/site";

export function Wordmark({ className = "text-ink" }: { className?: string }) {
  return <Link href="/" aria-label={`${site.name}, home`} className={`font-brand text-[32px] leading-none tracking-[-0.02em] ${className}`}>{site.name}</Link>;
}
