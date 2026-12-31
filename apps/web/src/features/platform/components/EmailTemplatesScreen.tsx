"use client";

import { useState } from "react";
import type { EmailTemplate } from "@marunthagam/api-client";
import { Badge, Button, Callout, PageHeader, Skeleton } from "@marunthagam/ui";
import { FormSheet } from "@/components/FormSheet";
import { problemMessage } from "@/lib/problem";
import { useEmailTemplates } from "../emailTemplateQueries";
import { usePlatformStaff } from "../session";
import { EmailLayoutForm } from "./EmailLayoutForm";
import { EmailTemplateEditor } from "./EmailTemplateEditor";

/** /platform/email-templates (NTF-09): the wording of every email. Staff only; the API checks platform.email.manage on every call. */
export function EmailTemplatesScreen() {
  const allowed = usePlatformStaff()?.permissions?.includes("platform.email.manage") ?? false;
  const templates = useEmailTemplates(allowed);
  const [code, setCode] = useState<string | null>(null);
  const [footerOpen, setFooterOpen] = useState(false);
  const data = templates.data;
  const items = data?.items ?? [];
  const open = items.find((t) => t.code === code);

  if (open && data?.layout) {
    // A save gives a new version, so the form starts again from what is stored.
    return <EmailTemplateEditor key={`${open.code}-${open.version}`} template={open} layoutVersion={data.layout.version ?? 0} sendingEnabled={data.sendingEnabled ?? false} onBack={() => setCode(null)} />;
  }

  const groups = [...new Set(items.map((t) => t.category ?? ""))];
  return (
    <div className="flex flex-col gap-4" data-testid="email-templates">
      <PageHeader
        eyebrow="Platform"
        title="Email templates"
        description="The wording of every email Marunthagam sends. A change is used from the next email on."
        className="mb-0"
        actions={data ? <Button variant="outline" onClick={() => setFooterOpen(true)} data-testid="email-footer">Edit footer</Button> : undefined}
      />
      <FormSheet open={footerOpen} title="Footer of every email" onClose={() => setFooterOpen(false)}>
        {data?.layout && <EmailLayoutForm layout={data.layout} onDone={() => setFooterOpen(false)} />}
      </FormSheet>
      {!allowed ? (
        <Callout tone="warning">You don&rsquo;t have permission to see the email templates.</Callout>
      ) : templates.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void templates.refetch()}>Try again</Button>}>
          {problemMessage(templates.error, "Couldn't load the emails.")}
        </Callout>
      ) : templates.isPending ? (
        <Skeleton className="h-64" />
      ) : (
        <>
          {!data?.sendingEnabled && <Callout tone="warning">Email isn&rsquo;t set up on this server, so nothing is being sent. You can still change the wording.</Callout>}
          {groups.map((group) => (
            <section key={group} className="flex flex-col gap-2" aria-label={group}>
              <h2 className="text-[13px] font-medium text-ink-3">{group}</h2>
              <ul className="flex flex-col divide-y divide-line rounded-card bg-raised shadow-[inset_0_0_0_1px_var(--line)]">
                {items.filter((t) => t.category === group).map((t) => <Row key={t.code} template={t} onEdit={() => setCode(t.code ?? null)} />)}
              </ul>
            </section>
          ))}
        </>
      )}
    </div>
  );
}

function Row({ template, onEdit }: { template: EmailTemplate; onEdit: () => void }) {
  return (
    <li className="flex flex-wrap items-center gap-x-4 gap-y-2 px-4 py-3" data-testid="email-template-row">
      <span className="min-w-0 flex-1 basis-52">
        <span className="block font-medium text-ink">{template.label}</span>
        <span className="block text-[12.5px] text-ink-3">{template.description}</span>
      </span>
      {template.customised && <Badge tint="blue">Changed</Badge>}
      <Button variant="outline" size="sm" onClick={onEdit} aria-label={`Edit ${template.label}`}>Edit</Button>
    </li>
  );
}
