"use client";

import { useMutation } from "@tanstack/react-query";
import { Button, Callout, Card } from "@marunthagam/ui";
import { fileNameFromDisposition } from "@/features/catalog/utils";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { triggerBlobDownload } from "@/features/admin/imports/queries";
import { problemMessage } from "@/lib/problem";

/** PLT-17: the whole business as one ZIP, for whoever may manage data exit. */
export function FullExportCard() {
  const permissions = usePermissions();
  const download = useMutation({
    mutationFn: async () => {
      const res = await api.download("/api/v1/data-residency/full-export", { accept: "*/*, application/problem+json;q=0.9" });
      triggerBlobDownload(res.blob, fileNameFromDisposition(res.contentDisposition, "meno-full-export.zip"));
    },
  });
  if (!permissions.has("data.exit.manage")) return null;
  return (
    <Card className="mb-4 flex flex-col gap-2 p-4" data-testid="full-export">
      <h2 className="text-[14px] font-medium text-ink">Download all your data</h2>
      <p className="text-[12.5px] text-ink-3">One ZIP with a CSV for each kind of record and a list of what it holds. It can contain restricted data, so keep it safe.</p>
      {download.isError && <Callout tone="critical">{problemMessage(download.error, "Couldn't build the download.")}</Callout>}
      <div>
        <Button size="sm" variant="outline" loading={download.isPending} onClick={() => download.mutate()}>
          Download ZIP
        </Button>
      </div>
    </Card>
  );
}
