"use client";

import { Button, Callout, PageHeader, Skeleton } from "@marunthagam/ui";
import { BusinessSettingsForm } from "@/features/settings/components/BusinessSettingsForm";
import { useSettings } from "@/features/settings/queries";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useDeviceOptions } from "../queries";
import { CountersCard } from "./CountersCard";
import { PrintTest } from "./HardwareChecks";
import { PrinterProfilesCard } from "./PrinterProfilesCard";

const SETTINGS_VIEW = "tenancy.settings.view";
const SETTINGS_MANAGE = "tenancy.settings.manage";
const DEVICE_VIEW = "sync.device.view";
const DEVICE_MANAGE = "sync.device.manage";

/** What goes on the bill: only the PRINTING group of the business settings (the API owns labels and limits). */
function BillSettings({ canManage }: { canManage: boolean }) {
  const settings = useSettings();
  if (settings.isPending) return <Skeleton className="h-64" />;
  if (settings.isError) {
    return (
      <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void settings.refetch()}>Try again</Button>}>
        {problemMessage(settings.error, "Couldn't load the bill settings.")}
      </Callout>
    );
  }
  const page = { ...settings.data, groups: (settings.data.groups ?? []).filter((g) => g.code === "PRINTING") };
  return <BusinessSettingsForm key={page.version} page={page} canManage={canManage} onReload={() => void settings.refetch()} />;
}

/** Printer profiles and counters per branch, as on the setup step. */
function PrinterHardware({ canManage }: { canManage: boolean }) {
  const options = useDeviceOptions();
  if (options.isPending) return <Skeleton className="h-40" />;
  if (options.isError) {
    return (
      <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void options.refetch()}>Try again</Button>}>
        {problemMessage(options.error, "Couldn't load the printer options.")}
      </Callout>
    );
  }
  return (
    <div className="grid gap-6 lg:grid-cols-2">
      <PrinterProfilesCard options={options.data} canManage={canManage} />
      <CountersCard options={options.data} canManage={canManage} />
    </div>
  );
}

/**
 * Printer settings (/admin/printing, ADM-03): what is printed on a bill, the printer profiles and counters of each
 * branch, and a browser test print. Each part needs its view permission; the API checks every call. Not built (P4):
 * the invoice layouts themselves (A4 / A5 / thermal / dot-matrix) and silent printing from the desktop app.
 */
export function PrintingSettingsScreen() {
  const permissions = usePermissions();
  const header = <PageHeader eyebrow="Administration" title="Printer settings" description="What your bills say, and how each branch and counter prints them." className="mb-0" />;

  if (permissions.isPending) return <div className="flex flex-col gap-4">{header}<Skeleton className="h-48" /></div>;
  const showBill = permissions.isError || permissions.has(SETTINGS_VIEW);
  const showHardware = permissions.isError || permissions.has(DEVICE_VIEW);
  if (!showBill && !showHardware) {
    return (
      <div className="flex flex-col gap-4" data-testid="printing-denied">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see printer settings. Ask the business owner if you need it.</Callout>
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-6" data-testid="printing-settings">
      {header}
      <Callout tone="info">Bill layouts (A4, A5, thermal and dot-matrix) and printing without the print window aren&rsquo;t built yet. These settings are saved for when they are.</Callout>
      {showBill && (
        <section className="flex flex-col gap-3" aria-labelledby="bill-heading">
          <h2 id="bill-heading" className="font-display text-[15px] font-semibold text-ink">On the bill</h2>
          <BillSettings canManage={permissions.has(SETTINGS_MANAGE)} />
        </section>
      )}
      {showHardware && <PrinterHardware canManage={permissions.has(DEVICE_MANAGE)} />}
      <PrintTest />
    </div>
  );
}
