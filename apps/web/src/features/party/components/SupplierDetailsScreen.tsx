"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect } from "react";
import { isApiError, type SupplierDetail } from "@meno/api-client";
import { Badge, Button, Callout, Card, PageHeader, Skeleton, formatDate } from "@meno/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useSupplier } from "../queries";
import { PartyMergedNotice } from "./PartyMergedNotice";
import { creditDaysText, stateText, supplierHref, supplierLedgerHref, supplierStatementHref, supplierOutstandingHref, supplierPaymentsHref, supplierPricesHref, supplierPurchasesHref, supplierReturnsHref } from "../utils";
import { PartyProfileCards } from "./PartyProfileCards";
import { SupplierBankCard } from "./SupplierBankCard";
import { PartyTermsCard } from "./PartyTermsCard";
import { PartyInterestCard } from "./PartyInterestCard";
import { PartyTaxCard } from "./PartyTaxCard";
import { PartyReminderCard } from "./PartyReminderCard";
import { PartyRoleLinkCard } from "./PartyRoleLinkCard";
import { PartyTransportCard } from "./PartyTransportCard";

const LIST = "/masters/suppliers/";

/** What the API can't hold yet; they arrive with the Add supplier page (PTY-01, PTY-15 to PTY-24). */
const NOT_BUILT = ["More than one bank account, and a UPI ID"];

/**
 * Supplier details (/masters/suppliers/[id], PTY-01), served at /masters/suppliers/detail?id= because the static export
 * can't pre-render ids (ADR-0003). Read-only profile and business details; contacts, licences, bank, tax and purchase
 * history need the Add supplier page and later modules, so a "Not built yet" block says so instead of inventing them.
 * Needs party.supplier.view; the API checks every call. Esc goes back to the list.
 */
export function SupplierDetailsScreen() {
  const id = useSearchParams().get("id") ?? "";
  const router = useRouter();
  const permissions = usePermissions();
  const supplier = useSupplier(id);
  const denied = (!permissions.isPending && !permissions.isError && !permissions.has("party.supplier.view")) || (supplier.isError && isApiError(supplier.error) && supplier.error.status === 403);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented) router.push(LIST);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [router]);

  const data = supplier.data;
  const header = (
    <PageHeader
      eyebrow={
        <>
          Masters /{" "}
          <Link href={LIST} className="hover:text-ink" data-testid="supplier-back">
            Suppliers
          </Link>
        </>
      }
      title={
        <span className="inline-flex flex-wrap items-center gap-2">
          {data?.name ?? "Supplier details"}
          {data && !data.active && <Badge tint="slate">Inactive</Badge>}
        </span>
      }
      description="Profile and business details."
      actions={
        id ? (
          <span className="flex flex-wrap gap-2">
            {permissions.has("purchase.supplierprice.view") && (
              <Link href={supplierPricesHref(id)} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10" data-testid="supplier-prices-link">
                Price list
              </Link>
            )}
            {permissions.has("reporting.purchase.view") && (
              <Link href={supplierPurchasesHref(id)} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10" data-testid="supplier-purchases-link">
                Purchase history
              </Link>
            )}
            {permissions.has("party.ledger.view") && (
              <Link href={supplierLedgerHref(id)} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10" data-testid="supplier-ledger-link">
                Ledger
              </Link>
            )}
            {permissions.has("party.ledger.view") && (
              <Link href={supplierStatementHref(id)} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10" data-testid="supplier-statement-link">
                Statement
              </Link>
            )}
            {permissions.has("party.outstanding.view") && (
              <Link href={supplierOutstandingHref(id)} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10" data-testid="supplier-outstanding-link">
                Outstanding
              </Link>
            )}
            {permissions.has("payment.supplier.view") && (
              <Link href={supplierPaymentsHref(id)} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10" data-testid="supplier-payments-link">
                {permissions.has("payment.supplier.manage") ? "Pay / Payments" : "Payments"}
              </Link>
            )}
            {permissions.has("returns.purchase.view") && (
              <Link href={supplierReturnsHref(id)} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10" data-testid="supplier-returns-link">
                Returns
              </Link>
            )}
          </span>
        ) : undefined
      }
      className="mb-0"
    />
  );

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see suppliers. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  if (!id) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">
          Pick a supplier from the <Link href={LIST} className="underline">list</Link> to see its details.
        </Callout>
      </div>
    );
  }
  if (supplier.isError) {
    const notFound = isApiError(supplier.error) && (supplier.error.status === 404 || supplier.error.status === 400);
    return (
      <div className="flex flex-col gap-4" data-testid={notFound ? "supplier-not-found" : undefined}>
        {header}
        <Callout
          tone="critical"
          action={
            notFound ? (
              <Link href={LIST} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10">
                Back to suppliers
              </Link>
            ) : (
              <Button variant="outline" size="sm" onClick={() => void supplier.refetch()}>
                Try again
              </Button>
            )
          }
        >
          {notFound ? "This supplier doesn't exist. It may have been removed, or the link is wrong." : problemMessage(supplier.error, "Couldn't load this supplier.")}
        </Callout>
      </div>
    );
  }
  if (supplier.isPending || !data) {
    return (
      <div className="flex flex-col gap-4" aria-busy="true" aria-label="Loading">
        {header}
        <Skeleton className="h-48" />
        <Skeleton className="h-32" />
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-6" data-testid="supplier-details">
      {header}
      <PartyMergedNotice intoId={data.mergedIntoId} intoName={data.mergedIntoName} href={supplierHref} noun="supplier" />
      <div className="grid gap-4 lg:grid-cols-2">
        <Profile supplier={data} />
        <Business supplier={data} />
      </div>
      <PartyProfileCards partyId={id} createPermission="party.supplier.create" profile={data.profile} />
      <SupplierBankCard supplierId={id} />
      <PartyTermsCard id={id} customer={false} />
      <PartyTransportCard id={id} />
      <PartyInterestCard id={id} customer={false} />
      <PartyTaxCard id={id} supplier={true} />
      <PartyReminderCard id={id} customer={false} />
      <PartyRoleLinkCard id={id} customer={false} />
      <NotBuilt />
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

function Profile({ supplier }: { supplier: SupplierDetail }) {
  return (
    <Card className="flex flex-col gap-4">
      <h2 className="text-[13.5px] font-medium text-ink">Profile</h2>
      <dl className="grid gap-x-6 gap-y-4 sm:grid-cols-2" data-testid="supplier-profile">
        <Fact label="Name">{supplier.name}</Fact>
        <Fact label="Print name">{supplier.printName}</Fact>
        <Fact label="Code">{supplier.code && <span className="font-mono">{supplier.code}</span>}</Fact>
        <Fact label="GSTIN">{supplier.gstin && <span className="font-mono">{supplier.gstin}</span>}</Fact>
        <Fact label="State">{stateText(supplier)}</Fact>
        <Fact label="Phone">{supplier.phone}</Fact>
      </dl>
    </Card>
  );
}

function Business({ supplier }: { supplier: SupplierDetail }) {
  return (
    <Card className="flex flex-col gap-4">
      <h2 className="text-[13.5px] font-medium text-ink">Business</h2>
      <dl className="grid gap-x-6 gap-y-4 sm:grid-cols-2" data-testid="supplier-business">
        <Fact label="Credit days">{creditDaysText(supplier)}</Fact>
        <Fact label="Status">{supplier.active ? "Active" : "Inactive"}</Fact>
        <Fact label="Added">{supplier.createdAt ? formatDate(supplier.createdAt) : ""}</Fact>
        <Fact label="Last updated">{supplier.updatedAt ? formatDate(supplier.updatedAt) : ""}</Fact>
      </dl>
    </Card>
  );
}

function NotBuilt() {
  return (
    <Card className="flex flex-col gap-2" data-testid="supplier-not-built">
      <h2 className="text-[13.5px] font-medium text-ink">Not built yet</h2>
      <ul className="list-disc pl-5 text-[13px] text-ink-2">
        {NOT_BUILT.map((n) => (
          <li key={n}>{n}</li>
        ))}
      </ul>
      <p className="text-[13px] text-ink-3">These come with later pages.</p>
    </Card>
  );
}
