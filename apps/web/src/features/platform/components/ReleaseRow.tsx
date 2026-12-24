"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import type { DesktopRelease } from "@marunthagam/api-client";
import { Badge, Button, Callout, Field, Input, Progress, formatDate, type Tint } from "@marunthagam/ui";
import { releaseHalt, type ReleaseHalt, type ReleaseHaltForm } from "@marunthagam/validation";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useAdvanceRelease, useHaltRelease, useResumeRelease } from "../queries";

const STATUS: Record<string, { label: string; tint: Tint }> = {
  DRAFT: { label: "Draft", tint: "slate" },
  ROLLING_OUT: { label: "Rolling out", tint: "blue" },
  HALTED: { label: "Halted", tint: "red" },
  COMPLETE: { label: "At everyone", tint: "green" },
};

/** One desktop version: where its rollout is, and the next move (next stage, halt, resume). */
export function ReleaseRow({ release: r, canManage }: { release: DesktopRelease; canManage: boolean }) {
  const advance = useAdvanceRelease();
  const resume = useResumeRelease();
  const halt = useHaltRelease();
  const [halting, setHalting] = useState(false);
  const status = STATUS[r.status ?? "DRAFT"] ?? { label: "Draft", tint: "slate" as Tint };
  const id = r.id ?? "";
  const version = r.version ?? 0;
  const error = advance.error ?? resume.error;
  const form = useForm<ReleaseHaltForm, unknown, ReleaseHalt>({ resolver: zodResolver(releaseHalt), defaultValues: { reason: "" } });

  const onHalt = form.handleSubmit(async (v) => {
    try {
      await halt.mutateAsync({ id, version, reason: v.reason });
      setHalting(false);
    } catch (e) {
      form.setError("reason", { type: "server", message: applyApiError(e, form.setError) ?? "Couldn't halt it." });
    }
  });

  return (
    <div className="flex flex-col gap-3 px-4 py-3">
      <div className="flex flex-wrap items-start gap-x-4 gap-y-2">
        <div className="min-w-0 flex-1 basis-64">
          <p className="flex flex-wrap items-center gap-2 text-[13.5px] text-ink">
            <span className="font-mono font-medium">{r.appVersion}</span>
            <Badge tint={status.tint}>{status.label}</Badge>
            <Badge tint="slate">{r.channel === "EARLY_ACCESS" ? "Early access" : "Stable"}</Badge>
          </p>
          {r.notes && <p className="mt-0.5 text-[12.5px] text-ink-3">{r.notes}</p>}
          {r.status === "HALTED" && r.haltReason && <p className="mt-0.5 text-[12.5px] text-ink-2">Halted: {r.haltReason}</p>}
          <p className="mt-0.5 text-[12px] text-ink-3">Listed {formatDate(r.createdAt)}</p>
        </div>
        <div className="w-full sm:w-[200px]">
          <Progress value={r.rolloutPercent ?? 0} label={`${r.appVersion} rollout`} />
          <p className="mt-1 text-[12px] text-ink-3" data-testid="release-percent">
            {r.rolloutPercent ?? 0} % of businesses
          </p>
        </div>
        {canManage && (r.status === "DRAFT" || r.status === "ROLLING_OUT") && (
          <div className="flex gap-1">
            <Button variant="outline" size="sm" disabled={advance.isPending} onClick={() => advance.mutate({ id, version })} data-testid={`release-advance-${r.appVersion}`}>
              {r.status === "DRAFT" ? "Start rollout" : "Next stage"}
            </Button>
            {r.status === "ROLLING_OUT" && (
              <Button variant="ghost" size="sm" onClick={() => setHalting(true)} data-testid={`release-halt-${r.appVersion}`}>
                Halt
              </Button>
            )}
          </div>
        )}
        {canManage && r.status === "HALTED" && (
          <Button variant="outline" size="sm" disabled={resume.isPending} onClick={() => resume.mutate({ id, version })} data-testid={`release-resume-${r.appVersion}`}>
            Resume
          </Button>
        )}
      </div>
      {halting && (
        <form onSubmit={onHalt} noValidate className="flex flex-col gap-2 sm:max-w-md" data-testid="halt-form">
          <Field label="Why are you halting it?" error={form.formState.errors.reason?.message} required>
            <Input autoComplete="off" data-testid="halt-reason" {...form.register("reason")} />
          </Field>
          <div className="flex gap-2">
            <Button type="submit" size="sm" disabled={form.formState.isSubmitting} data-testid="halt-confirm">
              Halt rollout
            </Button>
            <Button type="button" variant="ghost" size="sm" onClick={() => setHalting(false)}>
              Cancel
            </Button>
          </div>
        </form>
      )}
      {error && <Callout tone="critical">{problemMessage(error, "Couldn't change the rollout.")}</Callout>}
    </div>
  );
}
