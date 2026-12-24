"use client";

import Link from "next/link";
import { format, parseISO } from "date-fns";
import { Button, cn } from "@marunthagam/ui";
import { useCurrentShift } from "@/features/cashshift/queries";
import { useOnline } from "@/hooks/useOnline";
import { usePermissions } from "@/hooks/usePermissions";
import { useSessionUser } from "@/lib/session";
import { useReachable } from "@/stores/connection";

/** Who is billing, where, and in which shift. The bill's number is given by the server when it is saved. */
export function PosInfoStrip({ branchId, counter, heldCount, onRecall }: { branchId: string | undefined; counter: React.ReactNode; heldCount: number; onRecall: () => void }) {
  const canSeeShift = usePermissions().has("sales.shift.view");
  const shift = useCurrentShift(canSeeShift ? (branchId ?? "") : "");
  const user = useSessionUser();
  const network = useOnline();
  const reachable = useReachable();
  const online = network && reachable;

  return (
    <header className="flex flex-wrap items-center gap-x-4 gap-y-1.5 border-b border-line px-4 py-2 text-[12.5px] text-ink-3 sm:px-5">
      <h1 className="font-display text-[15px] font-semibold text-ink">POS billing</h1>
      {counter}
      {canSeeShift && shift.isSuccess && (
        <span data-testid="pos-shift">
          {shift.data?.openedAt ? (
            <>Shift opened <b className="font-medium text-ink">{format(parseISO(shift.data.openedAt), "hh:mm a").toLowerCase()}</b></>
          ) : (
            <Link className="underline underline-offset-2 hover:text-ink" href="/sales/cash-register/">No shift open</Link>
          )}
        </span>
      )}
      {user?.fullName && <span>Cashier <b className="font-medium text-ink">{user.fullName}</b></span>}
      <span className="ml-auto flex items-center gap-3">
        <span className={cn("inline-flex items-center gap-1.5", online ? "text-success" : "text-warning")} role="status" data-testid="pos-online">
          <span aria-hidden className="size-1.5 rounded-full bg-current" />
          {online ? "Online" : "Offline"}
        </span>
        {heldCount > 0 && <Button variant="outline" size="sm" className="rounded-pill" onClick={onRecall} data-testid="pos-held-count">{heldCount} held · F7</Button>}
      </span>
    </header>
  );
}
