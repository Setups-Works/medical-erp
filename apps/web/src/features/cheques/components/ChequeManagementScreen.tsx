"use client";

import { Callout, ReportPage, Tabs, TabsContent, TabsList, TabsTrigger } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { ChequeBooksTab } from "./ChequeBooksTab";
import { ChequeFormatsTab } from "./ChequeFormatsTab";
import { ChequeRegisterTab } from "./ChequeRegisterTab";

/**
 * Cheque management (/finance/cheques, ACC-16): the register of cheques issued (written, cleared, cancelled, void), the cheque books of each bank account with their
 * numbered leaves (issue the next leaf, void a spoiled one, print on the bank's leaf) and the print layouts of the leaves. Needs payment.cheque.view; changing needs
 * payment.cheque.manage. Printing uses the browser's print on a leaf-sized page.
 */
export function ChequeManagementScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("payment.cheque.view");
  const canManage = permissions.has("payment.cheque.manage");
  const header = { eyebrow: "Finance", title: "Cheque management", description: "Cheque books per bank account, writing and printing cheques, and the register of every cheque issued." };
  if (!permissions.isPending && !canView) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see cheques. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  return (
    <ReportPage {...header}>
      <Tabs defaultValue="register">
        <TabsList>
          <TabsTrigger value="register">Register</TabsTrigger>
          <TabsTrigger value="books">Cheque books</TabsTrigger>
          <TabsTrigger value="formats">Leaf formats</TabsTrigger>
        </TabsList>
        <TabsContent value="register"><ChequeRegisterTab canManage={canManage} /></TabsContent>
        <TabsContent value="books"><ChequeBooksTab canManage={canManage} /></TabsContent>
        <TabsContent value="formats"><ChequeFormatsTab canManage={canManage} /></TabsContent>
      </Tabs>
    </ReportPage>
  );
}
