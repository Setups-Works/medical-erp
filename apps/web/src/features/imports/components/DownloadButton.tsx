"use client";

import { useMutation } from "@tanstack/react-query";
import { Button, Icon } from "@marunthagam/ui";
import { importMessage, saveTextFile } from "../utils";

/** Fetches a CSV with the signed-in session (a plain link would carry no token) and saves it as a file. */
export function DownloadButton({ label, fileName, fetcher, variant = "outline", testId }: { label: string; fileName: string; fetcher: () => Promise<string>; variant?: "outline" | "ghost"; testId: string }) {
  const download = useMutation({ mutationFn: fetcher, onSuccess: (text) => saveTextFile(fileName, text) });
  return (
    <span className="inline-flex flex-col items-start gap-1">
      <Button variant={variant} loading={download.isPending} onClick={() => download.mutate()} data-testid={testId}>
        <Icon name="download" />
        {label}
      </Button>
      {download.isError && (
        <span role="alert" className="text-[12.5px] text-critical">
          {importMessage(download.error, "Couldn't download the file. Try again.")}
        </span>
      )}
    </span>
  );
}
