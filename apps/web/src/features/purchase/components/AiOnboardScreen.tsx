"use client";

import Link from "next/link";
import { Callout, PageHeader, Skeleton } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { AiReadiness } from "./AiReadiness";
import { OnboardMedicines } from "./OnboardMedicines";
import { BillWizard } from "./PurchaseImportScreen";

const NEEDS = ["assistant.items.propose", "catalog.item.manage", "purchase.import.manage"];

/**
 * Add medicines from a bill (/masters/items/ai-onboard, MKT-09): the Purchase import wizard with one more job in its
 * medicines step. The AI proposes the details of medicines the shop doesn't have; the person checks and adds each one, and
 * the bill then becomes a draft purchase. Without a provider key the page says what is needed and works by hand.
 */
export function AiOnboardScreen() {
  const permissions = usePermissions();
  const allowed = NEEDS.every((p) => permissions.has(p));
  return (
    <div className="flex flex-col gap-4" data-testid="ai-onboard">
      <PageHeader eyebrow={<Link href="/masters/items/" className="hover:text-ink">Medicines</Link>} title="Add medicines from a bill" description="Read a supplier's bill, add the medicines you don't have yet, and get a draft purchase." className="mb-0" />
      {permissions.isPending ? (
        <Skeleton className="h-40" />
      ) : allowed ? (
        <>
          <AiReadiness />
          <BillWizard Medicines={OnboardMedicines} />
        </>
      ) : (
        <Callout tone="warning">You don&rsquo;t have permission to add medicines from a bill. Ask the business owner if you need it.</Callout>
      )}
    </div>
  );
}
