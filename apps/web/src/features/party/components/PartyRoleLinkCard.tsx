"use client";

import { useState } from "react";
import { Button, Callout, Card, Skeleton, formatMoney } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCustomers, useSuppliers } from "../queries";
import { ContraPanel } from "./ContraPanel";
import { useCreateRoleLink, useNetPosition, useRemoveRoleLink, useRoleLink } from "../linkQueries";

/**
 * One business that is both a customer and a supplier (PTY-25). Links the two records and, when the tenant setting is
 * on, shows what they owe less what is owed to them. Shown, never posted: setting one against the other needs the
 * party's agreement (R-35).
 */
export function PartyRoleLinkCard({ id, customer }: { id: string; customer: boolean }) {
  const permissions = usePermissions();
  const link = useRoleLink(id);
  const create = useCreateRoleLink(id);
  const remove = useRemoveRoleLink(id);
  const [text, setText] = useState("");
  const q = searchTerm(useDebouncedValue(text));
  const suppliers = useSuppliers({ q, active: true }, 0);
  const customers = useCustomers({ q, active: true }, 0);
  const l = link.data;
  const net = useNetPosition(id, Boolean(l));
  const hits = customer ? suppliers : customers;
  if (link.isPending) return <Skeleton className="h-16" />;
  if (link.isError) return null;
  const canManage = permissions.has("party.rolelink.manage");
  if (!l && !canManage) return null;

  return (
    <Card className="flex flex-col gap-3" data-testid="role-link">
      <h2 className="text-[13.5px] font-medium text-ink">{customer ? "Also a supplier" : "Also a customer"}</h2>
      {(create.isError || remove.isError) && <Callout tone="critical">{problemMessage(create.error ?? remove.error, "Couldn't change the link.")}</Callout>}
      {l ? (
        <>
          <p className="text-[13.5px] text-ink" data-testid="role-link-name">{customer ? `Supplier: ${l.supplierName}` : `Customer: ${l.customerName}`}</p>
          {net.data && (
            <div className="flex flex-col gap-0.5 text-[13px]" data-testid="net-position">
              <span>{`They owe you ${formatMoney(net.data.receivable)}; you owe them ${formatMoney(net.data.payable)}.`}</span>
              <span className="font-medium text-ink">{net.data.netSide === "NIL" ? "Nothing is owed either way." : `On balance ${net.data.netSide === "DR" ? "they owe you" : "you owe them"} ${formatMoney(net.data.net)}.`}</span>
              <span className="text-[12px] text-ink-3">{net.data.note}</span>
            </div>
          )}
          {net.data && <ContraPanel customerId={l.customerId ?? ""} partyId={id} />}
          {canManage && <Button variant="ghost" size="sm" className="self-start" loading={remove.isPending} onClick={() => remove.mutate(l.id ?? "")} data-testid="role-unlink">Unlink</Button>}
        </>
      ) : (
        <SearchPicker
          label={customer ? "Link the same business as a supplier" : "Link the same business as a customer"}
          placeholder="Search by name, code or GSTIN"
          testId="role-link-picker"
          text={text}
          onTextChange={setText}
          hits={hits.data?.items?.map((p) => ({ id: p.id ?? "", title: p.name ?? "", code: p.code, detail: p.gstin }))}
          searching={hits.isFetching}
          active={Boolean(q)}
          error={hits.isError ? problemMessage(hits.error, "Couldn't search.") : null}
          emptyText="No active match."
          onPick={(other) => create.mutate(customer ? { supplierId: other, customerId: id } : { supplierId: id, customerId: other })}
        />
      )}
    </Card>
  );
}
