"use client";

import { useState } from "react";
import { Button, Callout, ReportPage, Tabs, TabsContent, TabsList, TabsTrigger } from "@marunthagam/ui";
import { OFFER_VIEW } from "@/features/offers/utils";
import { usePermissions } from "@/hooks/usePermissions";
import { useVoucherOptions } from "../queries";
import { VOUCHER_MANAGE, VOUCHER_VIEW } from "../utils";
import { FlashSales } from "./FlashSales";
import { SellVoucherDialog } from "./SellVoucherDialog";
import { VoucherDialog } from "./VoucherDialog";
import { VoucherList } from "./VoucherList";

/** Gift vouchers and flash sales (/crm/vouchers, CRM-09). Someone who may see only one of the two gets only that tab. */
export function VouchersScreen() {
  const permissions = usePermissions();
  const ready = !permissions.isPending && !permissions.isError;
  const canView = ready && permissions.has(VOUCHER_VIEW);
  const canManage = ready && permissions.has(VOUCHER_MANAGE);
  const flash = ready && permissions.has(OFFER_VIEW);
  const options = useVoucherOptions(canView);
  const [selling, setSelling] = useState(false);
  const [open, setOpen] = useState<string | null>(null);
  const [tab, setTab] = useState<string | null>(null);
  const shown = tab ?? (ready && !canView ? "flash" : "vouchers");
  const header = { eyebrow: "CRM", title: "Gift vouchers", description: "Vouchers customers buy and spend later, and prices for a short time." };

  if (ready && !canView && !flash) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see gift vouchers. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  return (
    <>
      <ReportPage
        {...header}
        actions={
          canManage && shown === "vouchers" && (
            <Button onClick={() => setSelling(true)} disabled={!options.data} data-testid="voucher-sell">
              Sell voucher
            </Button>
          )
        }
      >
        <Tabs value={shown} onValueChange={setTab}>
          <TabsList>
            {!(ready && !canView) && <TabsTrigger value="vouchers">Vouchers</TabsTrigger>}
            {flash && <TabsTrigger value="flash">Flash sales</TabsTrigger>}
          </TabsList>
          <TabsContent value="vouchers" className="pt-4">
            <VoucherList enabled={canView} onOpen={setOpen} />
          </TabsContent>
          <TabsContent value="flash" className="pt-4">
            <FlashSales />
          </TabsContent>
        </Tabs>
      </ReportPage>
      {selling && options.data && (
        <SellVoucherDialog
          options={options.data}
          onClose={() => setSelling(false)}
          onSold={(id) => {
            setSelling(false);
            setOpen(id);
          }}
        />
      )}
      {open && <VoucherDialog id={open} canManage={canManage} tenders={options.data?.tenders ?? []} onClose={() => setOpen(null)} />}
    </>
  );
}
