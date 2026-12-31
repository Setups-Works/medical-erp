"use client";

import { useState } from "react";
import { upiId } from "@marunthagam/validation";
import { Button, Callout, Card, Field, Input, PageHeader, Skeleton } from "@marunthagam/ui";
import { DocumentMasterList } from "@/features/sales/components/DocumentMasterList";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useSaveSettings, useSettings } from "../queries";
import { BankAccountsSection } from "./BankAccountsSection";
import { CardTerminalsSection } from "./CardTerminalsSection";

const UPI_KEY = "invoice.upi_id";
const SETTINGS_VIEW = "tenancy.settings.view";
const SETTINGS_MANAGE = "tenancy.settings.manage";
const MODES_VIEW = "sales.master.view";
const MODES_MANAGE = "sales.master.manage";
const BANK_VIEW = "payment.bank.view";
const BANK_MANAGE = "payment.bank.manage";

/** The business's UPI ID (setting `invoice.upi_id`, printed as the QR on bills). Blank clears it. */
function UpiCard({ canManage }: { canManage: boolean }) {
  const settings = useSettings();
  const save = useSaveSettings();
  // null = untouched, so the saved value shows without copying server data into state.
  const [draft, setDraft] = useState<string | null>(null);
  const [error, setError] = useState<string>();
  const item = settings.data?.groups?.flatMap((g) => g.settings ?? []).find((s) => s.key === UPI_KEY);

  if (settings.isPending) return <Skeleton className="h-28" />;
  if (settings.isError || !item) {
    return (
      <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void settings.refetch()} data-testid="upi-retry">Try again</Button>}>
        {settings.isError ? problemMessage(settings.error, "Couldn't load the UPI ID.") : "Couldn't load the UPI ID."}
      </Callout>
    );
  }

  const saved = item.value ?? "";
  const value = draft ?? saved;
  const submit = (e: React.FormEvent) => {
    e.preventDefault();
    const next = value.trim();
    const check = next ? upiId.safeParse(next) : null;
    if (check && !check.success) {
      setError(check.error.issues[0]?.message);
      return;
    }
    setError(undefined);
    save.mutate({ values: { [UPI_KEY]: next }, version: settings.data?.version ?? 0 }, { onSuccess: () => setDraft(null), onError: () => void settings.refetch() });
  };

  return (
    <Card className="flex flex-col gap-3 p-4">
      <form onSubmit={submit} noValidate className="flex flex-col gap-3 sm:max-w-[420px]">
        <Field label="UPI ID" error={error} hint="Shown on the bill as a UPI QR code, for example shop@bank. Leave blank for no QR.">
          <Input autoComplete="off" value={value} maxLength={100} disabled={!canManage} onChange={(e) => setDraft(e.target.value)} className="font-mono" data-testid="upi-input" />
        </Field>
        {save.isError && <Callout tone="critical">{problemMessage(save.error, "Couldn't save the UPI ID.")}</Callout>}
        {canManage && (
          <div className="flex items-center gap-3">
            <Button type="submit" size="sm" loading={save.isPending} disabled={value.trim() === saved} data-testid="upi-save">
              Save UPI ID
            </Button>
            <span role="status" className="text-[12.5px] text-ink-3">{save.isSuccess && draft === null ? "Saved." : ""}</span>
          </div>
        )}
      </form>
    </Card>
  );
}

/**
 * Payment settings (/admin/payment-modes, ADM-02): the business UPI ID, the payment modes, the card machines and the bank accounts. Each part shows
 * only with its view permission (tenancy.settings.view, sales.master.view, payment.bank.view) and changes need the matching
 * manage one; the API checks every call.
 */
export function PaymentSettingsScreen() {
  const permissions = usePermissions();
  const header = <PageHeader eyebrow="Administration" title="Payment settings" description="How you take and make payments: your UPI ID, your payment modes, your card machines and your bank accounts." className="mb-0" />;

  if (permissions.isPending) return <div className="flex flex-col gap-4">{header}<Skeleton className="h-48" /></div>;
  const showUpi = permissions.isError || permissions.has(SETTINGS_VIEW);
  const showModes = permissions.isError || permissions.has(MODES_VIEW);
  const showBanks = permissions.isError || permissions.has(BANK_VIEW);
  if (!showUpi && !showModes && !showBanks) {
    return (
      <div className="flex flex-col gap-4" data-testid="payment-settings-denied">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see payment settings. Ask the business owner if you need it.</Callout>
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-6" data-testid="payment-settings">
      {header}
      {showUpi && (
        <section className="flex flex-col gap-3" aria-labelledby="upi-heading">
          <h2 id="upi-heading" className="font-display text-[15px] font-semibold text-ink">UPI</h2>
          <UpiCard canManage={permissions.has(SETTINGS_MANAGE)} />
        </section>
      )}
      {showModes && (
        <section className="flex flex-col gap-3" aria-labelledby="modes-heading">
          <h2 id="modes-heading" className="font-display text-[15px] font-semibold text-ink">Payment modes</h2>
          <DocumentMasterList kind="payment-modes" canManage={permissions.has(MODES_MANAGE)} />
        </section>
      )}
      {showModes && (
        <section className="flex flex-col gap-3" aria-labelledby="terminals-heading">
          <h2 id="terminals-heading" className="font-display text-[15px] font-semibold text-ink">Card machines</h2>
          <CardTerminalsSection canManage={permissions.has(MODES_MANAGE)} />
        </section>
      )}
      {showBanks && (
        <section className="flex flex-col gap-3" aria-labelledby="banks-heading">
          <h2 id="banks-heading" className="font-display text-[15px] font-semibold text-ink">Bank accounts</h2>
          <BankAccountsSection canManage={permissions.has(BANK_MANAGE)} />
        </section>
      )}
    </div>
  );
}
