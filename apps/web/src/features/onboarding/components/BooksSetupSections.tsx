"use client";

import Link from "next/link";
import { BankAccountsSection } from "@/features/settings/components/BankAccountsSection";
import { usePermissions } from "@/hooks/usePermissions";
import { useCompany } from "../queries";
import { ChartSection } from "./ChartSection";
import { OpeningCheckCard } from "./OpeningCheckCard";

const LINK = "self-start text-[13px] font-medium text-ink underline underline-offset-2";

/** The rest of the books wizard (ACX-11): chart of accounts, bank accounts, GST registration and opening balances. */
export function BooksSetupSections() {
  const permissions = usePermissions();
  const company = useCompany();
  return (
    <div className="mt-8 flex flex-col gap-8">
      <ChartSection />
      {permissions.has("payment.bank.view") && (
        <section aria-labelledby="books-bank-title" className="flex flex-col gap-2">
          <h2 id="books-bank-title" className="text-[14px] font-medium text-ink">
            Bank accounts
          </h2>
          <BankAccountsSection canManage={permissions.has("payment.bank.manage")} />
        </section>
      )}
      <section aria-labelledby="books-gst-title" className="flex flex-col gap-1.5" data-testid="books-gst">
        <h2 id="books-gst-title" className="text-[14px] font-medium text-ink">
          GST registration
        </h2>
        <p className="text-[13px] text-ink-2">
          {company.data?.gstin ? <>GSTIN <span className="font-mono">{company.data.gstin}</span></> : "No GSTIN is recorded for this business."}
        </p>
        <Link href="/onboarding/pharmacy/" className={LINK}>
          Change it on the company step
        </Link>
      </section>
      <section aria-labelledby="books-openings-title" className="flex flex-col gap-1.5">
        <h2 id="books-openings-title" className="text-[14px] font-medium text-ink">
          Opening balances
        </h2>
        <p className="text-[13px] text-ink-2">Bring in what is owed and what you own on the books start date. Ledger openings are switched on in Settings.</p>
        <Link href="/onboarding/data/" className={LINK}>
          Import opening balances
        </Link>
        <OpeningCheckCard />
      </section>
    </div>
  );
}
