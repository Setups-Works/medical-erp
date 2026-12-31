"use client";

import { PageHeader, Tabs, TabsContent, TabsList, TabsTrigger } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { AuditScreen } from "@/features/reports/components/AuditScreen";
import { AuditExportPanel } from "./AuditExportPanel";
import { AuditIntegrityPanel } from "./AuditIntegrityPanel";
import { AuditStreamsPanel } from "./AuditStreamsPanel";

/**
 * Audit logs (/admin/audit): the log itself (PLT-12, the same screen as the Audit report), "Verify records" for the
 * tamper-evident chain (SEC-01), and download and streaming (ADM-18). A tab shows only to people who hold its
 * permission; the API checks every call again.
 */
export function AuditLogsScreen() {
  const permissions = usePermissions();
  const canVerify = permissions.has("audit.log.view");
  const canExport = permissions.has("audit.log.export");
  const canStream = permissions.has("audit.stream.manage");

  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="Administration" title="Audit logs" description="Who changed what, and when. Entries can't be edited or removed, and any tampering is detectable." className="mb-0" />
      <Tabs defaultValue="log">
        <TabsList>
          <TabsTrigger value="log">Log</TabsTrigger>
          {canVerify && <TabsTrigger value="verify">Verify records</TabsTrigger>}
          {canExport && <TabsTrigger value="download">Download</TabsTrigger>}
          {canStream && <TabsTrigger value="stream">Stream</TabsTrigger>}
        </TabsList>
        <TabsContent value="log">
          <AuditScreen hideHeader />
        </TabsContent>
        {canVerify && (
          <TabsContent value="verify">
            <AuditIntegrityPanel />
          </TabsContent>
        )}
        {canExport && (
          <TabsContent value="download">
            <AuditExportPanel />
          </TabsContent>
        )}
        {canStream && (
          <TabsContent value="stream">
            <AuditStreamsPanel />
          </TabsContent>
        )}
      </Tabs>
    </div>
  );
}
