"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useQuarantinedBills } from "@/features/devices/offlineQueries";
import { useShortcut } from "@/hooks/useGoToShortcuts";
import { usePermissions } from "@/hooks/usePermissions";
import { deviceBridge } from "@/lib/desktopDevice";
import { shortcutKeys } from "@/config/shortcuts";
import { useReachable } from "@/stores/connection";
import { useKeyText, Button, Icon, cn, formatInstantInZone } from "@marunthagam/ui";
import { useOfflineState } from "../store";
import { syncNow } from "../sync";

const ISSUES = "/admin/devices/";

/** The desktop app's sync state in the top bar (DSK-02): online or offline, the copy's age, waiting bills, Sync now. */
export function SyncStatus() {
  return deviceBridge()?.catalogue ? <Status /> : null;
}

function Status() {
  const keyText = useKeyText();
  const router = useRouter();
  const reachable = useReachable();
  const { refreshedAt, waiting, heldBack, syncing } = useOfflineState();
  const canSeeIssues = usePermissions().has("sync.device.view");
  const quarantined = useQuarantinedBills(canSeeIssues && reachable);
  const issues = quarantined.data?.items?.length ?? heldBack;
  const sync = () => void syncNow(true);
  useShortcut("desktop.sync-now-dsk", sync);
  useShortcut("desktop.open-sync-issues", () => router.push(ISSUES));

  const copy = refreshedAt ? formatInstantInZone(refreshedAt, "Asia/Kolkata") : null;
  return (
    <div className="flex items-center gap-1 text-[12.5px] whitespace-nowrap" data-testid="sync-status">
      <span role="status" className={cn("flex items-center gap-1.5 px-1.5", reachable ? "text-ink-3" : "text-warning")} data-testid="sync-state">
        <span aria-hidden className={cn("size-1.5 rounded-pill", reachable ? "bg-success" : "bg-warning")} />
        <span className="sr-only sm:not-sr-only">{reachable ? "Online" : "Offline"}</span>
        <span className="hidden text-ink-4 xl:inline" data-testid="sync-copy">{copy ? `copy ${copy}` : "no offline copy"}</span>
        {waiting.length > 0 && <span className="text-ink" data-testid="sync-waiting">{waiting.length} <span className="sr-only md:not-sr-only">waiting</span></span>}
      </span>
      <Button variant="ghost" size="icon" onClick={sync} loading={syncing} aria-label={`Sync now (${keyText(shortcutKeys("desktop.sync-now-dsk"))})`} title={`Sync now (${keyText(shortcutKeys("desktop.sync-now-dsk"))})`} data-testid="sync-now">
        <Icon name="refresh" />
      </Button>
      {issues > 0 && (
        <Link href={ISSUES} className="flex items-center gap-1 rounded-tab px-1.5 py-1 text-critical hover:bg-hover" title={`Sync issues (${keyText(shortcutKeys("desktop.open-sync-issues"))})`} data-testid="sync-issues">
          <Icon name="alert" className="size-3.5" />
          {issues} <span className="sr-only md:not-sr-only">sync {issues === 1 ? "issue" : "issues"}</span>
        </Link>
      )}
    </div>
  );
}
