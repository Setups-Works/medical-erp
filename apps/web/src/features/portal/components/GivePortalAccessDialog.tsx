"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { toast } from "sonner";
import type { PortalLink, TradeConnections } from "@marunthagam/api-client";
import { Button, Callout, Dialog, DialogContent, Field, Select, formatDate } from "@marunthagam/ui";
import { inviteRetailerForm, type InviteRetailerValues } from "@marunthagam/validation";
import { CustomerPick, type PickedCustomer } from "@/features/crm/components/CustomerPick";
import { applyApiError } from "@/lib/problem";
import { useGivePortalAccess } from "../accessQueries";

type Props = { open: boolean; branches: NonNullable<TradeConnections["branches"]>; onClose: () => void };

export function GivePortalAccessDialog({ open, ...rest }: Props) {
  return (
    <Dialog open={open} onOpenChange={(o) => !o && rest.onClose()}>
      {open && <GiveForm {...rest} />}
    </Dialog>
  );
}

/** The one-time link, shown once: Marunthagam keeps only its fingerprint. */
export function PortalLinkCard({ link, onClose }: { link: PortalLink; onClose: () => void }) {
  return (
    <DialogContent
      title={`Link for ${link.customerName}`}
      description={`Send it to them yourself. It works once, until ${link.expiresAt ? formatDate(link.expiresAt) : "it expires"}, and lets them choose a password.`}
      footer={
        <>
          <Button
            variant="outline"
            onClick={() =>
              void navigator.clipboard.writeText(link.link ?? "").then(
                () => toast.success("Link copied."),
                () => toast.error("Couldn't copy. Select the link and copy it."),
              )
            }
          >
            Copy link
          </Button>
          <Button onClick={onClose}>Done</Button>
        </>
      }
    >
      <p className="select-all break-all font-mono text-[13px] text-ink" data-testid="portal-new-link">
        {link.link}
      </p>
      <p className="mt-3 text-[13px] text-ink-3">
        Shop code for signing in later: <span className="font-mono text-ink">{link.shopCode}</span>
      </p>
      <p className="mt-1 text-[12.5px] text-ink-3">You won&rsquo;t see this link again. Anyone who opens it first can order for this customer, so send it only to them.</p>
    </DialogContent>
  );
}

function GiveForm({ branches, onClose }: Omit<Props, "open">) {
  const give = useGivePortalAccess();
  const [error, setError] = useState<string | null>(null);
  const [customer, setCustomer] = useState<PickedCustomer | null>(null);
  const [made, setMade] = useState<PortalLink | null>(null);
  const form = useForm<InviteRetailerValues>({ resolver: zodResolver(inviteRetailerForm), defaultValues: { customerId: "", branchId: branches.length === 1 ? (branches[0]?.id ?? "") : "", showStockQty: true } });
  const errors = form.formState.errors;
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      setMade(await give.mutateAsync(v));
    } catch (e) {
      setError(applyApiError(e, form.setError, { TRADE_CUSTOMER_INACTIVE: "customerId", PORTAL_CUSTOMER_HAS_ACCESS: "customerId", TRADE_BRANCH_INVALID: "branchId" }));
    }
  });
  if (made) return <PortalLinkCard link={made} onClose={onClose} />;
  return (
    <DialogContent
      title="Give portal access"
      description="For a customer who doesn't use Marunthagam. They see the rates on their price list."
      footer={
        <>
          <Button type="button" variant="outline" onClick={onClose} disabled={give.isPending}>
            Cancel
          </Button>
          <Button type="submit" form="portal-give-form" loading={give.isPending} data-testid="portal-give-submit">
            Make link
          </Button>
        </>
      }
    >
      <form id="portal-give-form" noValidate onSubmit={(e) => void submit(e)} className="flex flex-col gap-3">
        {error && <Callout tone="critical">{error}</Callout>}
        <CustomerPick
          picked={customer}
          onPick={(c) => {
            setCustomer(c);
            form.setValue("customerId", c?.id ?? "", { shouldValidate: Boolean(c) });
          }}
        />
        {errors.customerId && (
          <p role="alert" className="text-[12.5px] text-critical">
            {errors.customerId.message}
          </p>
        )}
        <Field label="Orders go to" error={errors.branchId?.message} required>
          <Controller control={form.control} name="branchId" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} placeholder="Choose a branch" options={branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} />} />
        </Field>
        <Field label="What they see of your stock">
          <Controller
            control={form.control}
            name="showStockQty"
            render={({ field }) => (
              <Select
                value={field.value ? "QTY" : "STATUS"}
                onValueChange={(v) => field.onChange(v === "QTY")}
                options={[
                  { value: "QTY", label: "The quantity in stock" },
                  { value: "STATUS", label: "Only whether it is in stock" },
                ]}
              />
            )}
          />
        </Field>
      </form>
    </DialogContent>
  );
}
