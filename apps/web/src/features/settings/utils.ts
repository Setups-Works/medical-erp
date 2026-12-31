import type { IconName } from "@marunthagam/ui";
import { settingFieldName } from "@marunthagam/validation";
import type { SettingGroup, SettingItem } from "@marunthagam/api-client";

/**
 * The admin pages that exist today, for the Settings home tiles. A tile shows only when the person holds its view
 * permission and its page is built (NAVIGATION.md "Administration"): add a line here in the PR that ships a page.
 */
export const ADMIN_TILES: { href: string; label: string; description: string; icon: IconName; permission: string }[] = [
  { href: "/admin/users/", label: "Users", description: "Staff accounts, their roles and branches.", icon: "users", permission: "identity.user.view" },
  { href: "/admin/roles/", label: "Roles", description: "What each role may do, and who holds it.", icon: "shield", permission: "identity.role.view" },
  { href: "/admin/permissions/", label: "Permissions", description: "Every permission against every role.", icon: "key", permission: "identity.role.view" },
  { href: "/admin/number-series/", label: "Number series", description: "How invoices and other documents are numbered.", icon: "receipt", permission: "tenancy.numbering.manage" },
  { href: "/admin/payment-modes/", label: "Payment settings", description: "Your UPI ID, payment modes and bank accounts.", icon: "receipt", permission: "sales.master.view" },
  { href: "/admin/printing/", label: "Printer settings", description: "What bills say, printer profiles and counters.", icon: "printer", permission: "sync.device.view" },
  { href: "/admin/notifications/", label: "Notification settings", description: "Alert rules, who gets them, and email.", icon: "alert", permission: "notification.rule.view" },
  { href: "/gst/settings/", label: "GST configuration", description: "GST registrations, tax rates and HSN rates.", icon: "landmark", permission: "taxation.settings.manage" },
  { href: "/admin/imports/", label: "Import centre", description: "Bring in medicines from a spreadsheet and review the results.", icon: "upload", permission: "imports.job.view" },
  { href: "/reports/audit/", label: "Audit log", description: "Who changed what, and when.", icon: "books", permission: "audit.log.view" },
];

export const visibleTiles = (has: (permission: string) => boolean) => ADMIN_TILES.filter((t) => has(t.permission));

export const SETTINGS_CONFLICT_MESSAGE = "Someone changed these settings. Reload to see the latest, then make your change again.";
export const LIMIT_CONFLICT_MESSAGE = "Someone changed this limit. Reload to see the latest, then try again.";

export const settingsOf = (groups: SettingGroup[] | undefined): SettingItem[] => (groups ?? []).flatMap((g) => g.settings ?? []);

/** Form values (one text per setting, flat field names) as the server holds them now. */
export function settingsToForm(groups: SettingGroup[] | undefined): Record<string, string> {
  return Object.fromEntries(settingsOf(groups).flatMap((s) => (s.key ? [[settingFieldName(s.key), s.value ?? s.defaultValue ?? ""]] : [])));
}

/** Only the settings whose value differs from the server's, by API key: this is all a save sends. */
export function changedSettings(groups: SettingGroup[] | undefined, values: Record<string, string>): Record<string, string> {
  const out: Record<string, string> = {};
  for (const s of settingsOf(groups)) {
    if (!s.key) continue;
    const next = values[settingFieldName(s.key)];
    if (next !== undefined && next !== (s.value ?? s.defaultValue ?? "")) out[s.key] = next;
  }
  return out;
}

/** The API's keys → the form's field names, so a problem's `field` finds its input. */
export const settingFieldNames = (groups: SettingGroup[] | undefined): Record<string, string> =>
  Object.fromEntries(settingsOf(groups).flatMap((s) => (s.key ? [[s.key, settingFieldName(s.key)]] : [])));

/** "10.00" → "10.00" as typed; no limit (null / undefined) → "". */
export const limitToField = (pct: string | null | undefined): string => pct ?? "";

/** True when the typed limit means something different from the saved one ("10" equals "10.00", "" equals none). */
export function limitChanged(saved: string | null | undefined, typed: string): boolean {
  const t = typed.trim();
  if (t === "" || saved == null) return t !== (saved ?? "");
  return Number(t) !== Number(saved);
}
