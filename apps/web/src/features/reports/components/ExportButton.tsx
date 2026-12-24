"use client";

import { Button, Icon } from "@marunthagam/ui";
import { toast } from "sonner";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useReportExport, type ReportExportRequest } from "../queries";

type ExportButtonProps = {
  /** The permission that allows the download (the API checks it again). The button is not shown without it. */
  permission: string;
  request: ReportExportRequest;
  /** Turn off while the filters are not valid (e.g. From after To), so no request is sent. */
  disabled?: boolean;
  label?: string;
  "data-testid"?: string;
};

/**
 * "Download CSV" for a report page, for the ReportPage `actions` slot. Sends the filters on screen and saves the file the
 * API answers with. It prepares a file for the person to keep; it never files anything anywhere (AGENTS.md rule 15).
 */
export function ExportButton({ permission, request, disabled, label = "Download CSV", "data-testid": testId = "export-csv" }: ExportButtonProps) {
  const permissions = usePermissions();
  const exporter = useReportExport();
  if (!permissions.has(permission)) return null;

  const download = () =>
    exporter.mutate(request, {
      onSuccess: (name) => toast.success(`Downloaded ${name}.`),
      onError: (error) => toast.error(problemMessage(error, "Couldn't download the report. Try again.")),
    });

  return (
    <Button variant="outline" size="sm" onClick={download} loading={exporter.isPending} disabled={disabled} data-nav="export" data-testid={testId}>
      <Icon name="download" />
      {label}
    </Button>
  );
}
