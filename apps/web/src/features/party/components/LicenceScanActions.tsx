"use client";

import { useRef } from "react";
import { Button, Input } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useDownloadLicenceScan, useUploadLicenceScan } from "../licenceQueries";

const ACCEPT = ".pdf,.jpg,.jpeg,.png";

/** Upload, replace and download the scan of one licence. */
export function LicenceScanActions({ partyId, licenceId, number, hasScan, createPermission }: { partyId: string; licenceId: string; number: string; hasScan: boolean; createPermission: string }) {
  const permissions = usePermissions();
  const input = useRef<HTMLInputElement>(null);
  const upload = useUploadLicenceScan(partyId);
  const download = useDownloadLicenceScan(partyId);
  const error = upload.error ?? download.error;

  return (
    <div className="mt-1 flex flex-wrap items-center gap-2">
      {hasScan && (
        <Button variant="outline" size="sm" loading={download.isPending} onClick={() => download.mutate({ licenceId, number })} data-testid="licence-scan-download">
          Download scan
        </Button>
      )}
      {permissions.has(createPermission) && (
        <>
          <Input
            ref={input}
            type="file"
            accept={ACCEPT}
            className="sr-only w-px"
            tabIndex={-1}
            aria-label={`Scan of licence ${number}`}
            data-testid="licence-scan-input"
            onChange={(e) => {
              const file = e.target.files?.[0];
              if (file) upload.mutate({ licenceId, file });
              e.target.value = "";
            }}
          />
          <Button variant="ghost" size="sm" loading={upload.isPending} onClick={() => input.current?.click()}>
            {hasScan ? "Replace scan" : "Upload scan"}
          </Button>
        </>
      )}
      {error && (
        <p role="alert" className="text-[12.5px] text-critical">
          {problemMessage(error, "Couldn't handle the scan.")}
        </p>
      )}
    </div>
  );
}
