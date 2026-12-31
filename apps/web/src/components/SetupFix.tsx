"use client";

import { useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { isApiError } from "@marunthagam/api-client";
import { Button, Callout } from "@marunthagam/ui";
import type { DocumentMasterKind } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { SeriesSetup } from "@/features/onboarding/components/SeriesSetupSection";
import { DocumentMasterForm } from "@/features/sales/components/DocumentMasterForm";
import { WarehouseForm } from "@/features/warehouses/components/WarehouseForm";
import { usePermissions } from "@/hooks/usePermissions";

type Fix = { label: string; permission: string } & ({ master: DocumentMasterKind } | { form: "numbering" | "warehouse" } | { href: string });

/** What can be missing, the button that adds it and who may. A small form opens here; a bigger page opens beside, so nothing typed is lost. */
const FIXES = {
  "payment-mode": { label: "Add payment mode", permission: "sales.master.manage", master: "payment-modes" },
  numbering: { label: "Create numbers", permission: "tenancy.numbering.manage", form: "numbering" },
  "number-series": { label: "Open number series", permission: "tenancy.numbering.manage", href: "/admin/number-series/" },
  warehouse: { label: "Add warehouse", permission: "tenancy.warehouse.manage", form: "warehouse" },
  "financial-year": { label: "Open financial years", permission: "accounting.yearclose.manage", href: "/finance/year-closing/" },
  "staff-access": { label: "Open users", permission: "identity.user.manage", href: "/admin/users/" },
  customer: { label: "Add customer", permission: "party.customer.create", href: "/masters/customers/new/" },
  supplier: { label: "Add supplier", permission: "party.supplier.create", href: "/masters/suppliers/new/" },
  medicine: { label: "Add medicine", permission: "catalog.item.manage", href: "/masters/items/new/" },
  doctor: { label: "Add doctor", permission: "compliance.doctor.manage", href: "/masters/doctors/" },
  company: { label: "Open company", permission: "tenancy.company.manage", href: "/admin/company/" },
} satisfies Record<string, Fix>;

export type SetupNeed = keyof typeof FIXES;

/** What an API refusal says is missing, whatever the document: its numbering, the financial year or the person's branch. */
export function setupNeedOf(error: unknown): SetupNeed | undefined {
  if (!isApiError(error)) return undefined;
  const { code } = error;
  // Switched off or run out: the series is there and has to be changed, not created.
  if (code.startsWith("TENANCY_NUMBER_SERIES")) return code === "TENANCY_NUMBER_SERIES_MISSING" ? "numbering" : "number-series";
  if (code.endsWith("_NO_FINANCIAL_YEAR")) return "financial-year";
  return code.endsWith("_NO_BRANCH") ? "staff-access" : undefined;
}

type Props = { need: SetupNeed; /** The branch the numbers are for. */ branchId?: string; /** Something was added: clear the message, or try again. */ onAdded?: () => void; "data-testid"?: string };

/** The button that adds what a message says is missing. Nothing is shown to people who may not add it. */
export function SetupFix({ need, branchId, onAdded, "data-testid": testId = `fix-${need}` }: Props) {
  const allowed = usePermissions().has(FIXES[need].permission);
  const qc = useQueryClient();
  const [open, setOpen] = useState(false);
  if (!allowed) return null;
  const fix: Fix = FIXES[need];
  // Whatever screen asked reads its lists again, so the new entry is there to choose.
  const reload = () => void qc.invalidateQueries();
  const button = (onClick: () => void) => <Button type="button" variant="outline" size="sm" onClick={onClick} data-testid={testId}>{fix.label}</Button>;

  if ("href" in fix) {
    return button(() => {
      window.open(fix.href, "_blank");
      window.addEventListener("focus", reload, { once: true });
    });
  }
  const close = () => {
    setOpen(false);
    reload();
  };
  return (
    <>
      {button(() => setOpen(true))}
      <FormSheet open={open} title={fix.label} onClose={close}>
        {/* The sheet sits inside the bill's own form: its Save and its keys must not reach the bill underneath. */}
        <div onSubmit={(e) => e.stopPropagation()} onKeyDown={(e) => e.stopPropagation()}>
          {"master" in fix ? (
            <DocumentMasterForm kind={fix.master} onDone={close} />
          ) : fix.form === "warehouse" ? (
            <WarehouseForm onDone={close} />
          ) : (
            <SeriesSetup
              branchId={branchId}
              onCreated={() => {
                toast.success("Numbers created. You can save now.");
                close();
                onAdded?.();
              }}
            />
          )}
        </div>
      </FormSheet>
    </>
  );
}

/** "This isn't set up yet" with the button that sets it up, or who to ask when the person may not. */
export function SetupNotice({ need, children, branchId, tone = "warning", title, onAdded, fixTestId, "data-testid": testId }: Omit<Props, "data-testid"> & { children: React.ReactNode; tone?: "warning" | "critical"; title?: string; "data-testid"?: string; /** The button's own test id. */ fixTestId?: string }) {
  const allowed = usePermissions().has(FIXES[need].permission);
  return (
    <Callout tone={tone} title={title} action={allowed ? <SetupFix need={need} branchId={branchId} onAdded={onAdded} data-testid={fixTestId} /> : undefined} data-testid={testId}>
      {children}
      {!allowed && " Ask the business owner to set it up."}
    </Callout>
  );
}
