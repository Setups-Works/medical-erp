"use client";

import { useState } from "react";
import type { StatusNotice } from "@marunthagam/api-client";
import { Badge, Button, formatInstantInZone } from "@marunthagam/ui";
import { IMPACT, KIND, PHASE } from "@/features/status/labels";
import { useServiceStatus } from "@/features/status/queries";
import { STATUS_ZONE, useStatusNotices } from "../statusQueries";
import { ListState } from "./SecurityPart";
import { StatusNoticeForm } from "./StatusNoticeForm";
import { StatusUpdateForm } from "./StatusUpdateForm";

/** ADM-16: incidents and planned maintenance shown on /status and in the in-app banner. Entries are unpublished, never deleted. */
export function StatusNoticesPanel({ canManage }: { canManage: boolean }) {
  const notices = useStatusNotices();
  const publicStatus = useServiceStatus();
  const leadHours = publicStatus.data?.maintenanceLeadHours ?? 72;
  const [creating, setCreating] = useState(false);
  const [editing, setEditing] = useState<string | null>(null);
  const [posting, setPosting] = useState<string | null>(null);
  const items = notices.data?.items ?? [];

  return (
    <div className="flex flex-col gap-3 pt-3">
      <div className="flex items-center justify-between gap-3">
        <p className="text-[12.5px] text-ink-3">What customers see on the public status page and in the banner. Planned maintenance is announced at least {leadHours} hours ahead.</p>
        {canManage && !creating && (
          <Button variant="outline" onClick={() => setCreating(true)} data-testid="notice-new">
            New notice
          </Button>
        )}
      </div>
      {creating && <StatusNoticeForm leadHours={leadHours} onDone={() => setCreating(false)} />}
      <ListState query={notices} isEmpty={items.length === 0} emptyTitle="No incidents or maintenance recorded yet.">
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="notice-list">
          {items.map((n) => (
            <li key={`${n.id}-${n.version}`} className="px-4 py-3" data-testid="notice-row">
              {editing === n.id ? (
                <StatusNoticeForm notice={n} leadHours={leadHours} onDone={() => setEditing(null)} />
              ) : (
                <NoticeRow n={n} canManage={canManage} posting={posting === n.id} onEdit={() => setEditing(n.id ?? "")} onPost={() => setPosting(posting === n.id ? null : (n.id ?? ""))} onDone={() => setPosting(null)} />
              )}
            </li>
          ))}
        </ul>
      </ListState>
    </div>
  );
}

function NoticeRow({ n, canManage, posting, onEdit, onPost, onDone }: { n: StatusNotice; canManage: boolean; posting: boolean; onEdit: () => void; onPost: () => void; onDone: () => void }) {
  const closed = n.state === "RESOLVED" || n.state === "CANCELLED";
  return (
    <div>
      <div className="flex flex-wrap items-start gap-x-4 gap-y-2">
        <div className="min-w-0 flex-1 basis-64">
          <p className="flex flex-wrap items-center gap-2 text-[13.5px] text-ink">
            <span className="font-medium">{n.title}</span>
            <Badge tint="slate">{KIND[n.kind ?? ""]}</Badge>
            <Badge tint="slate">{PHASE[n.state ?? ""] ?? n.state}</Badge>
            <Badge tint={n.published ? "green" : "slate"}>{n.published ? "On the status page" : "Not published"}</Badge>
          </p>
          <p className="mt-0.5 text-[12.5px] text-ink-3">{IMPACT[n.impact ?? ""]} · {formatInstantInZone(n.startsAt, STATUS_ZONE)}{n.endsAt ? ` to ${formatInstantInZone(n.endsAt, STATUS_ZONE)}` : ""}</p>
          <p className="mt-0.5 text-[12px] text-ink-3">{n.updates?.at(-1)?.message}</p>
        </div>
        {canManage && (
          <div className="flex gap-2">
            {!closed && <Button variant="outline" size="sm" onClick={onPost} data-testid={`notice-update-${n.id}`}>Post update</Button>}
            <Button variant="outline" size="sm" onClick={onEdit} data-testid={`notice-edit-${n.id}`}>Change</Button>
          </div>
        )}
      </div>
      {posting && <StatusUpdateForm notice={n} onDone={onDone} />}
    </div>
  );
}
