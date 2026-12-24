"use client";

import type { PortalMe } from "@marunthagam/api-client";
import { Button, Icon, Wordmark, cn } from "@marunthagam/ui";
import { useTheme } from "@/hooks/useTheme";

type Props = { me?: PortalMe; onSignOut?: () => void; signingOut?: boolean; narrow?: boolean; children: React.ReactNode };

/** The portal's own frame: no Marunthagam menu, only whose portal this is, which shop is signed in and the way out. */
export function PortalShell({ me, onSignOut, signingOut, narrow = false, children }: Props) {
  const { scheme, toggle } = useTheme();
  return (
    <div className="min-h-dvh bg-paper" data-testid="portal">
      <header className="flex h-14 items-center justify-between gap-3 px-4 sm:px-6">
        <Wordmark size={26} />
        <div className="flex items-center gap-1">
          <Button variant="ghost" size="icon" onClick={toggle} aria-label={scheme === "dark" ? "Switch to light" : "Switch to dark"}>
            <Icon name={scheme === "dark" ? "sun" : "moon"} />
          </Button>
          {onSignOut && (
            <Button variant="ghost" size="sm" onClick={onSignOut} loading={signingOut} data-testid="portal-sign-out">
              Sign out
            </Button>
          )}
        </div>
      </header>
      <main className={cn("mx-auto w-full px-4 pt-4 pb-12 sm:px-6", narrow ? "max-w-[452px] sm:pt-12" : "max-w-5xl")}>
        {me && (
          <div className="mb-5">
            <h1 className="font-display text-[24px] leading-[1.15] font-semibold tracking-[-0.022em] text-ink">{me.distributorName}</h1>
            <p className="mt-1 text-[13.5px] text-ink-3">
              Ordering for {me.shopName}. Shop code <span className="font-mono whitespace-nowrap text-ink">{me.shopCode}</span>
            </p>
          </div>
        )}
        {children}
      </main>
    </div>
  );
}
