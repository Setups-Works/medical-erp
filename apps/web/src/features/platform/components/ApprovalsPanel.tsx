"use client";

import { useState } from "react";
import { Button, Field, Select } from "@marunthagam/ui";
import { usePlatformStaff } from "../session";
import { REQUEST_FILTER } from "../privilegedLabels";
import { useApprovals, usePrivilegedOptions } from "../privilegedQueries";
import { ApprovalRequestForm } from "./ApprovalRequestForm";
import { ApprovalRow } from "./ApprovalRow";
import { ListState } from "./SecurityPart";

/** Two-person rule: a destructive action (like suspending a business) is done only after a second person approves. */
export function ApprovalsPanel() {
  const staff = usePlatformStaff();
  const can = (p: string) => staff?.permissions?.includes(p) ?? false;
  const options = usePrivilegedOptions();
  const [status, setStatus] = useState("PENDING");
  const [asking, setAsking] = useState(false);
  const list = useApprovals(status === "ANY" ? "" : status);
  const items = list.data?.items ?? [];
  const dual = (options.data?.actions ?? []).filter((a) => a.twoPerson && can(a.permissionCode ?? ""));

  return (
    <div className="flex flex-col gap-3 pt-3">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="max-w-2xl text-[12.5px] text-ink-3">
          Actions that need a second person: {(options.data?.actions ?? []).filter((a) => a.twoPerson).map((a) => a.label).join(", ") || "none"}. Once approved, the person who asked can do it once within the approval time.
          {!options.data?.twoPersonEnforced && " The rule is not enforced yet: switch it on under Settings."}
        </p>
        {can("platform.privileged.request") && dual.length > 0 && !asking && (
          <Button variant="outline" onClick={() => setAsking(true)} data-testid="approval-new">
            Ask for approval
          </Button>
        )}
      </div>
      {asking && <ApprovalRequestForm actions={dual} onDone={() => setAsking(false)} onCancel={() => setAsking(false)} />}
      <div className="sm:max-w-[220px]">
        <Field label="Show">
          <Select value={status} onValueChange={setStatus} options={[...REQUEST_FILTER, { value: "USED", label: "Used" }]} data-testid="approval-filter" />
        </Field>
      </div>
      <ListState query={list} isEmpty={items.length === 0} emptyTitle="No requests here.">
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="approval-list">
          {items.map((a) => (
            <li key={`${a.id}-${a.version}`} data-testid="approval-row">
              <ApprovalRow item={a} me={staff?.id ?? ""} canApprove={can("platform.privileged.approve")} canRequest={can("platform.privileged.request")} />
            </li>
          ))}
        </ul>
      </ListState>
    </div>
  );
}
