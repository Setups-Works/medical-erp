"use client";

import { Callout, PageHeader, Tabs, TabsContent, TabsList, TabsTrigger } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { AdmissionsTab } from "./AdmissionsTab";
import { ClaimsTab } from "./ClaimsTab";
import { PayersTab } from "./PayersTab";

/** /admin/integrations/hospital (INT-09, INT-13, INT-14): admissions, ward indents, IP bills, payers and claims. */
export function HospitalScreen() {
  const permissions = usePermissions();
  const header = <PageHeader eyebrow="Integrations" title="Hospital pharmacy" description="Ward indents and IP bills, with what the patient and the payer owe." />;
  if (!permissions.isPending && !permissions.has("hospital.ip.view")) return <div className="flex flex-col gap-4">{header}<Callout tone="warning">You don’t have access to the hospital pharmacy.</Callout></div>;
  const claims = permissions.has("hospital.claim.manage");
  return (
    <div className="flex max-w-4xl flex-col gap-4">
      {header}
      <Tabs defaultValue="admissions">
        <TabsList aria-label="Hospital pharmacy">
          <TabsTrigger value="admissions">Admissions</TabsTrigger>
          <TabsTrigger value="payers">Payers</TabsTrigger>
          {claims && <TabsTrigger value="claims">Claims</TabsTrigger>}
        </TabsList>
        <TabsContent value="admissions"><AdmissionsTab /></TabsContent>
        <TabsContent value="payers"><PayersTab /></TabsContent>
        {claims && <TabsContent value="claims"><ClaimsTab /></TabsContent>}
      </Tabs>
    </div>
  );
}
