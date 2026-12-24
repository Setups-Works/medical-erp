"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { toast } from "sonner";
import type { TradeConnections, TradeInvite } from "@marunthagam/api-client";
import { Button, Callout, Dialog, DialogContent, Field, Select, formatDate } from "@marunthagam/ui";
import { inviteRetailerForm, type InviteRetailerValues } from "@marunthagam/validation";
import { CustomerPick, type PickedCustomer } from "@/features/crm/components/CustomerPick";
import { applyApiError } from "@/lib/problem";
import { useInviteRetailer } from "../queries";

type Props = { open: boolean; branches: NonNullable<TradeConnections["branches"]>; days?: number; onClose: () => void };

/** Make a one-time code for a customer. It is shown once: Marunthagam keeps only its fingerprint. */
export function InviteRetailerDialog({ open, ...rest }: Props) {
  return (
    <Dialog open={open} onOpenChange={(o) => !o && rest.onClose()}>
      {open && <InviteForm {...rest} />}
    </Dialog>
  );
}

function InviteForm({ branches, days, onClose }: Omit<Props, "open">) {
  const invite = useInviteRetailer();
  const [error, setError] = useState<string | null>(null);
  const [customer, setCustomer] = useState<PickedCustomer | null>(null);
  const [made, setMade] = useState<TradeInvite | null>(null);
  const form = useForm<InviteRetailerValues>({ resolver: zodResolver(inviteRetailerForm), defaultValues: { customerId: "", branchId: branches.length === 1 ? (branches[0]?.id ?? "") : "", showStockQty: true } });
  const errors = form.formState.errors;
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      setMade(await invite.mutateAsync(v));
    } catch (e) {
      setError(applyApiError(e, form.setError, { TRADE_CUSTOMER_INACTIVE: "customerId", TRADE_BRANCH_INVALID: "branchId" }));
    }
  });

  if (made)
    return (
      <DialogContent
        title={`Code for ${made.customerName}`}
        description={`Give it to them yourself. It works once, until ${made.expiresAt ? formatDate(made.expiresAt) : "it expires"}.`}
        footer={
          <>
            <Button
              variant="outline"
              onClick={() =>
                void navigator.clipboard.writeText(made.code ?? "").then(
                  () => toast.success("Code copied."),
                  () => toast.error("Couldn't copy. Write the code down."),
                )
              }
            >
              Copy code
            </Button>
            <Button onClick={onClose}>Done</Button>
          </>
        }
      >
        <p className="select-all text-center font-mono text-[24px] tracking-wider text-ink" data-testid="trade-new-code">
          {made.code}
        </p>
        <p className="mt-3 text-center text-[12.5px] text-ink-3">You won&rsquo;t see this code again. If it is lost, cancel it and make a new one.</p>
      </DialogContent>
    );

  return (
    <DialogContent
      title="Invite a retailer"
      description={`They enter the code in their Marunthagam${days ? ` within ${days} days` : ""} and can then order at the rates on their price list.`}
      footer={
        <>
          <Button type="button" variant="outline" onClick={onClose} disabled={invite.isPending}>
            Cancel
          </Button>
          <Button type="submit" form="trade-invite-form" loading={invite.isPending} data-testid="trade-invite-submit">
            Make code
          </Button>
        </>
      }
    >
      <form id="trade-invite-form" noValidate onSubmit={(e) => void submit(e)} className="flex flex-col gap-3">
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
