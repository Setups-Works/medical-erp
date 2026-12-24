"use client";

import { toast } from "sonner";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { CustomFieldsCard } from "@/features/customFields/components/CustomFieldsCard";
import { useEffect, useRef, useState } from "react";
import { isApiError, type CustomerDetail } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, PageHeader, Skeleton, formatDate } from "@marunthagam/ui";
import { customerHistoryHref } from "@/features/crm/utils";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCustomer } from "../queries";
import { creditDaysText, customerHref, customerLedgerHref, customerStatementHref, customerOutstandingHref, partyTypeLabel, stateText } from "../utils";
import { PartyMergedNotice } from "./PartyMergedNotice";
import { CustomerHealthCard } from "./CustomerHealthCard";
import { PartyProfileCards } from "./PartyProfileCards";
import { SalesSetupCard } from "./SalesSetupCard";
import { PartyTermsCard } from "./PartyTermsCard";
import { PartyInterestCard } from "./PartyInterestCard";
import { PartyTaxCard } from "./PartyTaxCard";
import { PartyReminderCard } from "./PartyReminderCard";
import { EditCustomerDialog } from "@/features/pos/components/EditCustomerDialog";
import { WhatsAppConsent } from "./WhatsAppConsent";
import { PartyRoleLinkCard } from "./PartyRoleLinkCard";
import { PartyTransportCard } from "./PartyTransportCard";

const LIST = "/masters/customers/";

/**
 * Customer details (/masters/customers/[id], PTY-02), served at /masters/customers/detail?id= because the static export
 * can't pre-render ids (ADR-0003). Read-only profile and business details; address, age, gender, allergies, licences, credit limit
 * and sales history need the Add customer page and later modules, so a "Not built yet" block says so instead of inventing them.
 * Needs party.customer.view; the API checks every call. Esc goes back to the list.
 */
export function CustomerDetailsScreen() {
  const id = useSearchParams().get("id") ?? "";
  const router = useRouter();
  const permissions = usePermissions();
  const customer = useCustomer(id);
  const denied = (!permissions.isPending && !permissions.isError && !permissions.has("party.customer.view")) || (customer.isError && isApiError(customer.error) && customer.error.status === 403);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented) router.push(LIST);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [router]);

  const data = customer.data;
  const [editing, setEditing] = useState(false);
  const editButton = useRef<HTMLButtonElement>(null);
  const canEdit = Boolean(data) && permissions.has("party.customer.create") && !data?.mergedIntoId;
  // The history is for retail customers (a retailer has none) and needs the bills as well as the customer.
  const canHistory = data?.type === "CUSTOMER" && permissions.has("sales.invoice.view") && !data.mergedIntoId;
  const header = (
    <PageHeader
      eyebrow={
        <>
          Masters /{" "}
          <Link href={LIST} className="hover:text-ink" data-testid="customer-back">
            Customers
          </Link>
        </>
      }
      title={
        <span className="inline-flex flex-wrap items-center gap-2">
          {data?.name ?? "Customer details"}
          {data && !data.active && <Badge tint="slate">Inactive</Badge>}
        </span>
      }
      description="Profile and business details."
      actions={
        id && (canEdit || canHistory || permissions.has("party.ledger.view") || permissions.has("party.outstanding.view")) ? (
          <div className="flex flex-wrap items-center gap-2">
            {canEdit && (
              <Button ref={editButton} size="sm" onClick={() => setEditing(true)} data-testid="customer-edit">
                Edit customer
              </Button>
            )}
            {canHistory && (
              <Link href={customerHistoryHref(id)} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10" data-testid="customer-history-link">
                History
              </Link>
            )}
            {permissions.has("party.ledger.view") && (
              <Link href={customerLedgerHref(id)} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10" data-testid="customer-ledger-link">
                Ledger
              </Link>
            )}
            {permissions.has("party.ledger.view") && (
              <Link href={customerStatementHref(id)} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10" data-testid="customer-statement-link">
                Statement
              </Link>
            )}
            {permissions.has("party.outstanding.view") && (
              <Link href={customerOutstandingHref(id)} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10" data-testid="customer-outstanding-link">
                Outstanding
              </Link>
            )}
          </div>
        ) : undefined
      }
      className="mb-0"
    />
  );

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see customers. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  if (!id) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">
          Pick a customer from the <Link href={LIST} className="underline">list</Link> to see its details.
        </Callout>
      </div>
    );
  }
  if (customer.isError) {
    const notFound = isApiError(customer.error) && (customer.error.status === 404 || customer.error.status === 400);
    return (
      <div className="flex flex-col gap-4" data-testid={notFound ? "customer-not-found" : undefined}>
        {header}
        <Callout
          tone="critical"
          action={
            notFound ? (
              <Link href={LIST} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10">
                Back to customers
              </Link>
            ) : (
              <Button variant="outline" size="sm" onClick={() => void customer.refetch()}>
                Try again
              </Button>
            )
          }
        >
          {notFound ? "This customer doesn't exist. It may have been removed, or the link is wrong." : problemMessage(customer.error, "Couldn't load this customer.")}
        </Callout>
      </div>
    );
  }
  if (customer.isPending || !data) {
    return (
      <div className="flex flex-col gap-4" aria-busy="true" aria-label="Loading">
        {header}
        <Skeleton className="h-48" />
        <Skeleton className="h-32" />
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-6" data-testid="customer-details">
      {header}
      <PartyMergedNotice intoId={data.mergedIntoId} intoName={data.mergedIntoName} href={customerHref} noun="customer" />
      <div className="grid gap-4 lg:grid-cols-2">
        <Profile customer={data} />
        <Business customer={data} />
      </div>
      <WhatsAppConsent partyId={id} />
      {editing && (
        <EditCustomerDialog
          id={id}
          onClose={() => setEditing(false)}
          onClosed={() => editButton.current?.focus()}
          onSaved={() => {
            setEditing(false);
            toast.success("Customer saved.");
          }}
        />
      )}
      <PartyProfileCards partyId={id} createPermission="party.customer.create" profile={data.profile} />
      <PartyTermsCard id={id} customer={true} />
      <PartyTransportCard id={id} />
      <PartyInterestCard id={id} customer={true} />
      <PartyTaxCard id={id} supplier={false} />
      <PartyReminderCard id={id} customer={true} />
      <PartyRoleLinkCard id={id} customer={true} />
      {data.type === "CUSTOMER" ? <CustomerHealthCard customerId={id} /> : <SalesSetupCard customerId={id} />}
      <CustomFieldsCard target="PARTY" recordId={id} />
    </div>
  );
}

function Fact({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className="min-w-0">
      <dt className="text-[12px] text-ink-3">{label}</dt>
      <dd className="mt-0.5 break-words text-[13.5px] text-ink">{children || <span className="text-ink-4">—</span>}</dd>
    </div>
  );
}

function Profile({ customer }: { customer: CustomerDetail }) {
  return (
    <Card className="flex flex-col gap-4">
      <h2 className="text-[13.5px] font-medium text-ink">Profile</h2>
      <dl className="grid gap-x-6 gap-y-4 sm:grid-cols-2" data-testid="customer-profile">
        <Fact label="Name">{customer.name}</Fact>
        <Fact label="Print name">{customer.printName}</Fact>
        <Fact label="Code">{customer.code && <span className="font-mono">{customer.code}</span>}</Fact>
        <Fact label="GSTIN">{customer.gstin && <span className="font-mono">{customer.gstin}</span>}</Fact>
        <Fact label="State">{stateText(customer)}</Fact>
        <Fact label="Type">{partyTypeLabel(customer.type ?? "CUSTOMER")}</Fact>
        <Fact label="Phone">{customer.phone}</Fact>
      </dl>
    </Card>
  );
}

function Business({ customer }: { customer: CustomerDetail }) {
  return (
    <Card className="flex flex-col gap-4">
      <h2 className="text-[13.5px] font-medium text-ink">Business</h2>
      <dl className="grid gap-x-6 gap-y-4 sm:grid-cols-2" data-testid="customer-business">
        <Fact label="Credit days">{creditDaysText(customer)}</Fact>
        <Fact label="Status">{customer.active ? "Active" : "Inactive"}</Fact>
        <Fact label="Added">{customer.createdAt ? formatDate(customer.createdAt) : ""}</Fact>
        <Fact label="Last updated">{customer.updatedAt ? formatDate(customer.updatedAt) : ""}</Fact>
      </dl>
    </Card>
  );
}
