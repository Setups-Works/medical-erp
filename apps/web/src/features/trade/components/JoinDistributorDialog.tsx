"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { toast } from "sonner";
import { Button, Callout, Dialog, DialogContent, Field, Input } from "@marunthagam/ui";
import { joinDistributorForm, type JoinDistributorValues } from "@marunthagam/validation";
import { searchTerm } from "@/features/catalog/utils";
import { useSuppliers } from "@/features/party/queries";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useJoinDistributor } from "../queries";

/** Enter the distributor's one-time code and say which of our suppliers it is; purchase orders go to that supplier. */
export function JoinDistributorDialog({ open, onClose }: { open: boolean; onClose: () => void }) {
  return (
    <Dialog open={open} onOpenChange={(o) => !o && onClose()}>
      {open && <JoinForm onClose={onClose} />}
    </Dialog>
  );
}

function JoinForm({ onClose }: { onClose: () => void }) {
  const join = useJoinDistributor();
  const [error, setError] = useState<string | null>(null);
  const [supplier, setSupplier] = useState<string | null>(null);
  const [text, setText] = useState("");
  const q = searchTerm(useDebouncedValue(text));
  const hits = useSuppliers({ q, active: true }, 0);
  const form = useForm<JoinDistributorValues>({ resolver: zodResolver(joinDistributorForm), defaultValues: { code: "", supplierId: "" } });
  const errors = form.formState.errors;
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      const d = await join.mutateAsync(v);
      toast.success(`Linked with ${d.name}. You can order now.`);
      onClose();
    } catch (e) {
      setError(applyApiError(e, form.setError, { TRADE_CODE_INVALID: "code", TRADE_OWN_CODE: "code", TRADE_SUPPLIER_INACTIVE: "supplierId" }));
    }
  });
  return (
    <DialogContent
      title="Link a distributor"
      description="They will see your orders, not your stock, prices or customers."
      footer={
        <>
          <Button type="button" variant="outline" onClick={onClose} disabled={join.isPending}>
            Cancel
          </Button>
          <Button type="submit" form="trade-join-form" loading={join.isPending} data-testid="trade-join-submit">
            Link
          </Button>
        </>
      }
    >
      <form id="trade-join-form" noValidate onSubmit={(e) => void submit(e)} className="flex flex-col gap-3">
        {error && <Callout tone="critical">{error}</Callout>}
        <Field label="Code from the distributor" error={errors.code?.message} required>
          <Input autoFocus autoComplete="off" maxLength={30} placeholder="XXXX-XXXX-XXXX" className="font-mono uppercase" {...form.register("code")} data-testid="trade-code" />
        </Field>
        {supplier ? (
          <div className="flex flex-wrap items-center gap-2 text-[13.5px]">
            <span className="text-ink-3">Your supplier</span>
            <span className="font-medium text-ink">{supplier}</span>
            <Button
              type="button"
              variant="ghost"
              size="sm"
              onClick={() => {
                setSupplier(null);
                setText("");
                form.setValue("supplierId", "");
              }}
            >
              Change
            </Button>
          </div>
        ) : (
          <SearchPicker
            label="Which of your suppliers is this?"
            placeholder="Search by name or code"
            testId="trade-supplier"
            text={text}
            onTextChange={setText}
            hits={hits.data?.items?.map((s) => ({ id: s.id ?? "", title: s.name ?? "", code: s.code, detail: s.gstin }))}
            searching={hits.isFetching}
            active={Boolean(q)}
            error={hits.isError ? problemMessage(hits.error, "Couldn't search the suppliers.") : null}
            emptyText="No active supplier matches. Add them under Suppliers first."
            fieldError={errors.supplierId?.message}
            required
            onPick={(id) => {
              setSupplier(hits.data?.items?.find((s) => s.id === id)?.name ?? "");
              form.setValue("supplierId", id, { shouldValidate: true });
            }}
          />
        )}
      </form>
    </DialogContent>
  );
}
