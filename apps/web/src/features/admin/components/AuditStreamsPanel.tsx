"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { Badge, Button, Callout, Card, ConfirmDialog, Field, Input, Skeleton } from "@marunthagam/ui";
import { auditStreamForm, type AuditStreamForm } from "@marunthagam/validation";
import { applyApiError, problemMessage } from "@/lib/problem";
import { formatDateTime } from "@/features/reports/utils";
import { useAuditStreams, useCreateAuditStream, useDeleteAuditStream, useRotateAuditStreamSecret, useUpdateAuditStream } from "@/features/reports/queries";

type Stream = NonNullable<ReturnType<typeof useAuditStreams>["data"]>[number];
type Pending = { kind: "rotate" | "delete"; stream: Stream } | null;

/**
 * Stream the audit log to a security tool (ADM-18): each new entry is posted, signed, to the addresses added here. The
 * signing secret is shown once when a stream is made or its secret renewed; Marunthagam never lists it again.
 */
export function AuditStreamsPanel() {
  const streams = useAuditStreams();
  const create = useCreateAuditStream();
  const update = useUpdateAuditStream();
  const rotate = useRotateAuditStreamSecret();
  const remove = useDeleteAuditStream();
  const [adding, setAdding] = useState(false);
  const [secret, setSecret] = useState<{ label: string; value: string } | null>(null);
  const [pending, setPending] = useState<Pending>(null);
  const [formError, setFormError] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const form = useForm<AuditStreamForm>({ resolver: zodResolver(auditStreamForm), defaultValues: { label: "", url: "" } });
  const { errors, isSubmitting } = form.formState;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      const made = await create.mutateAsync(v);
      setSecret({ label: made.endpoint?.label ?? v.label, value: made.secret ?? "" });
      form.reset();
      setAdding(false);
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { AUDIT_STREAM_URL_INVALID: "url", AUDIT_STREAM_LABEL_TAKEN: "label" }));
    }
  });

  const runPending = async () => {
    if (!pending) return;
    setActionError(null);
    try {
      if (pending.kind === "rotate") {
        const made = await rotate.mutateAsync(pending.stream.id ?? "");
        setSecret({ label: pending.stream.label ?? "", value: made.secret ?? "" });
      } else {
        await remove.mutateAsync(pending.stream.id ?? "");
      }
      setPending(null);
    } catch (e) {
      setActionError(problemMessage(e, "Couldn't do that."));
      setPending(null);
    }
  };

  if (streams.isError) return <Callout tone="critical">{problemMessage(streams.error, "Couldn't load the streams.")}</Callout>;

  return (
    <div className="flex max-w-3xl flex-col gap-4" data-testid="audit-streams">
      <div>
        <h2 className="text-[15px] font-medium text-ink">Stream to a security tool</h2>
        <p className="text-[13px] text-ink-3">
          New entries are sent in order to each address below, signed with that stream&rsquo;s secret (header <span className="font-mono">X-Meno-Signature</span>). A stream
          starts from now; use the download for older entries.
        </p>
      </div>

      {secret && (
        <Callout tone="warning" action={<Button variant="outline" size="sm" onClick={() => setSecret(null)}>Done</Button>}>
          <span className="block">Signing secret for {secret.label}. Copy it now: it isn&rsquo;t shown again.</span>
          <span className="mt-1 block break-all font-mono text-[12.5px]" data-testid="audit-stream-secret">{secret.value}</span>
        </Callout>
      )}
      {actionError && <Callout tone="critical">{actionError}</Callout>}

      {streams.isPending ? (
        <Skeleton className="h-20 w-full" />
      ) : (
        <ul className="flex flex-col gap-2">
          {(streams.data ?? []).map((s) => (
            <li key={s.id}>
              <Card className="flex flex-col gap-2 p-3" data-testid="audit-stream">
                <div className="flex flex-wrap items-center gap-2">
                  <span className="text-[14px] font-medium text-ink">{s.label}</span>
                  <Badge tint={!s.enabled ? "slate" : (s.failures ?? 0) > 0 ? "amber" : "green"}>{!s.enabled ? "Off" : (s.failures ?? 0) > 0 ? "Retrying" : "On"}</Badge>
                  <span className="ml-auto flex flex-wrap gap-2">
                    <Button variant="outline" size="sm" loading={update.isPending} onClick={() => update.mutate({ id: s.id ?? "", body: { label: s.label ?? "", url: s.url ?? "", enabled: !s.enabled } })}>
                      {s.enabled ? "Switch off" : "Switch on"}
                    </Button>
                    <Button variant="outline" size="sm" onClick={() => setPending({ kind: "rotate", stream: s })}>New secret</Button>
                    <Button variant="outline" size="sm" onClick={() => setPending({ kind: "delete", stream: s })}>Remove</Button>
                  </span>
                </div>
                <span className="break-all font-mono text-[12.5px] text-ink-3">{s.url}</span>
                <span className="text-[12.5px] text-ink-3">
                  Sent up to entry {s.deliveredUpTo ?? 0}
                  {s.lastDeliveredAt ? ` · last delivery ${formatDateTime(s.lastDeliveredAt)}` : ""}
                  {s.lastStatus ? ` · ${s.lastStatus}` : ""}
                </span>
              </Card>
            </li>
          ))}
          {(streams.data ?? []).length === 0 && !adding && <li className="text-[13px] text-ink-3">No streams yet.</li>}
        </ul>
      )}

      {adding ? (
        <Card className="p-4">
          <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="audit-stream-form">
            {formError && <Callout tone="critical">{formError}</Callout>}
            <Field label="Name" error={errors.label?.message} hint="What you call this tool, e.g. Security team SIEM." required>
              <Input autoComplete="off" autoFocus {...form.register("label")} />
            </Field>
            <Field label="Address" error={errors.url?.message} hint="Must start with https:// and be reachable from the internet." required>
              <Input autoComplete="off" inputMode="url" {...form.register("url")} />
            </Field>
            <div className="flex justify-end gap-2">
              <Button variant="ghost" onClick={() => { setAdding(false); form.reset(); setFormError(null); }}>Cancel</Button>
              <Button type="submit" loading={isSubmitting} data-testid="audit-stream-save">Start streaming</Button>
            </div>
          </form>
        </Card>
      ) : (
        <div>
          <Button variant="outline" onClick={() => setAdding(true)} data-testid="audit-stream-add">Add a stream</Button>
        </div>
      )}

      <ConfirmDialog
        open={pending !== null}
        onOpenChange={(o) => !o && setPending(null)}
        title={pending?.kind === "rotate" ? "Make a new secret?" : "Remove this stream?"}
        description={
          pending?.kind === "rotate"
            ? `The old secret for ${pending.stream.label} stops working at once; update the receiver with the new one.`
            : `Marunthagam stops sending entries to ${pending?.stream.label}. This can't be undone; add the stream again to restart it.`
        }
        confirmLabel={pending?.kind === "rotate" ? "Make new secret" : "Remove"}
        tone={pending?.kind === "delete" ? "destructive" : "default"}
        pending={rotate.isPending || remove.isPending}
        onConfirm={() => void runPending()}
      />
    </div>
  );
}
