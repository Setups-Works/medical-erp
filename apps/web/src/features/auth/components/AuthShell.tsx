"use client";

import Link from "next/link";
import { Button, Icon, Wordmark, cn } from "@marunthagam/ui";
import { useTheme } from "@/hooks/useTheme";

/**
 * Public pages. Phones: one centred column. 1024 px and up (counter PCs and the desktop app): a brand panel on the
 * left and the form centred vertically on the right, so a maximised window never leaves a small form stranded at the top.
 */
export function AuthShell({ children, wide = false }: { children: React.ReactNode; wide?: boolean }) {
  const { scheme, toggle } = useTheme();
  return (
    <div className="min-h-dvh bg-paper lg:grid lg:grid-cols-[minmax(360px,5fr)_7fr]">
      <aside className="hidden flex-col justify-between bg-side p-10 shadow-[inset_-1px_0_0_var(--line)] lg:flex" aria-hidden>
        <Wordmark size={34} />
        <div>
          <p className="font-display text-[32px] leading-[1.15] font-semibold tracking-[-0.022em] text-ink">Pharmacy Management, Simplified.</p>
          <p className="mt-3 max-w-[40ch] text-[14px] text-ink-3">Billing, stock, purchase and accounts for retail and wholesale pharmacies, in one place.</p>
        </div>
        <p className="text-[12px] text-ink-4">Marunthagam by Setups Works</p>
      </aside>
      <div className="flex min-h-dvh flex-col">
        <header className="flex h-14 items-center justify-between px-4 sm:px-6">
          <Link href="/login/" className="rounded-tab lg:invisible" aria-label="Marunthagam home">
            <Wordmark size={26} />
          </Link>
          <Button variant="ghost" size="icon" onClick={toggle} aria-label={scheme === "dark" ? "Switch to light" : "Switch to dark"}>
            <Icon name={scheme === "dark" ? "sun" : "moon"} />
          </Button>
        </header>
        <main className="flex w-full flex-1 flex-col px-4 pt-6 pb-12 sm:pt-12 lg:justify-center lg:pt-0">
          <div className={cn("mx-auto w-full", wide ? "max-w-[520px]" : "max-w-[420px]")}>{children}</div>
        </main>
        <footer className="px-4 pb-6 text-center text-[12px] text-ink-4 lg:hidden">Marunthagam by Setups Works · Pharmacy Management, Simplified.</footer>
      </div>
    </div>
  );
}

export function AuthHeading({ title, description }: { title: string; description?: React.ReactNode }) {
  return (
    <div className="mb-6">
      <h1 className="font-display text-[clamp(24px,3vw,28px)] leading-[1.15] font-semibold tracking-[-0.022em] text-ink">{title}</h1>
      {description && <p className="mt-2 text-[14px] text-ink-3">{description}</p>}
    </div>
  );
}
