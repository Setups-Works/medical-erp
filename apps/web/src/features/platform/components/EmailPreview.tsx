"use client";

import type { EmailPreview as Preview } from "@marunthagam/api-client";
import { Callout, Skeleton } from "@marunthagam/ui";

/**
 * The finished email as the reader gets it. Always light, also in the dark app: that is how it is sent. The page comes
 * from the API and runs in an empty sandbox (no scripts, no links, no access to this page).
 */
export function EmailPreview({ preview, stale, error }: { preview: Preview | undefined; stale: boolean; error: string | null }) {
  return (
    <section className="flex min-w-0 flex-col gap-2 lg:sticky lg:top-4" aria-label="Preview">
      <h2 className="text-[13px] font-medium text-ink-3">Preview with sample values</h2>
      {error && <Callout tone="critical">{error}</Callout>}
      {stale && preview && <Callout tone="warning">Fix the marked fields to update the preview.</Callout>}
      {preview ? (
        <div className="overflow-hidden rounded-card shadow-[inset_0_0_0_1px_var(--line)]">
          <p className="border-b border-line bg-side px-4 py-2.5 text-[13.5px] break-words text-ink" data-testid="email-preview-subject">{preview.subject}</p>
          <iframe title="Email preview" sandbox="" srcDoc={preview.html} className="block h-[640px] w-full" data-testid="email-preview" />
        </div>
      ) : (
        !error && <Skeleton className="h-[640px]" />
      )}
    </section>
  );
}
