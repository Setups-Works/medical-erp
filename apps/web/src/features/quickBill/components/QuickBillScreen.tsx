"use client";

import { Button, Callout, PageHeader, Select, Skeleton } from "@marunthagam/ui";
import { usePosOptions } from "@/features/pos/queries";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { setActiveBranch, useStoredBranch } from "@/stores/activeBranch";
import { QuickCounter } from "./QuickCounter";

/** Phone-first quick billing for a small shop (MOB-06, /sales/quick-bill, ADR-0031). */
export function QuickBillScreen() {
  const permissions = usePermissions();
  const canBill = permissions.has("sales.bill.create");
  const options = usePosOptions(canBill);
  const stored = useStoredBranch();
  const branches = options.data?.branches ?? [];
  const branchId = branches.find((b) => b.code === stored)?.code ?? branches[0]?.code;

  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="Sales" title="Quick bill" description="Walk-in bills from a phone, with a Bluetooth receipt printer." />
      {permissions.isPending || (canBill && options.isPending) ? (
        <div className="flex flex-col gap-3"><Skeleton className="h-10" /><Skeleton className="h-40" /></div>
      ) : !canBill ? (
        <div data-testid="quick-denied"><Callout tone="warning">You don&rsquo;t have permission to make counter bills. Ask the business owner if you need it.</Callout></div>
      ) : !options.data ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void options.refetch()}>Try again</Button>}>
          {problemMessage(options.error, "Couldn't load the billing counter.")}
        </Callout>
      ) : (
        <>
          {branches.length > 1 && (
            <div className="max-w-xs">
              <Select aria-label="Branch" value={branchId ?? ""} onValueChange={setActiveBranch} options={branches.map((b) => ({ value: b.code ?? "", label: b.label ?? "" }))} />
            </div>
          )}
          {/* Another branch holds different stock, so it starts a new bill. */}
          <QuickCounter key={branchId} branchId={branchId} options={options.data} />
        </>
      )}
    </div>
  );
}
