"use client";

import { useQueryClient } from "@tanstack/react-query";
import { Callout, PageHeader, Skeleton } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { useSettings } from "../queries";
import { visibleTiles } from "../utils";
import { AdminTiles } from "./AdminTiles";
import { BusinessSettingsForm } from "./BusinessSettingsForm";
import { DiscountLimitsSection } from "./DiscountLimitsSection";

function Section({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <section className="flex flex-col gap-3" aria-label={title}>
      <h2 className="text-[16px] font-medium text-ink">{title}</h2>
      {children}
    </section>
  );
}

/**
 * Settings home (/admin, PLT-13): the admin pages the person may open, the business settings (stock, pricing, printing)
 * and the discount limit per role. Each part shows only with its permission; the API checks every call again.
 */
export function SettingsHomeScreen() {
  const permissions = usePermissions();
  const qc = useQueryClient();
  const canViewSettings = permissions.has("tenancy.settings.view") || permissions.has("tenancy.settings.manage");
  const canManageSettings = permissions.has("tenancy.settings.manage");
  const canViewLimits = permissions.has("identity.role.view");
  const settings = useSettings(canViewSettings);
  const tiles = visibleTiles(permissions.has);

  const header = <PageHeader eyebrow="Administration" title="Settings" description="Set up the business, the people who use it and how billing and stock behave." className="mb-0" />;

  if (permissions.isPending) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Skeleton className="h-40" />
      </div>
    );
  }

  const nothing = tiles.length === 0 && !canViewSettings && !canViewLimits;

  return (
    <div className="flex flex-col gap-8" data-testid="settings-home">
      {header}
      {nothing && <Callout tone="info">There is nothing here for you yet. Ask the business owner if you need access.</Callout>}
      {tiles.length > 0 && (
        <Section title="Administration">
          <AdminTiles tiles={tiles} />
        </Section>
      )}
      {canViewSettings && (
        <Section title="Business settings">
          {settings.isPending ? (
            <Skeleton className="h-48" />
          ) : settings.isError || !settings.data ? (
            <Callout tone="critical">{problemMessage(settings.error, "Couldn't load the settings.")}</Callout>
          ) : (
            <BusinessSettingsForm key={settings.data.version} page={settings.data} canManage={canManageSettings} onReload={() => qc.invalidateQueries({ queryKey: keys.settings })} />
          )}
        </Section>
      )}
      {canViewLimits && (
        <Section title="Discount limits per role">
          <DiscountLimitsSection canManage={permissions.has("identity.role.manage")} />
        </Section>
      )}
    </div>
  );
}
