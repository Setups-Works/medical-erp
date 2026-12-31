import { describe, expect, it } from "vitest";
import type { SettingGroup } from "@marunthagam/api-client";
import { settingFieldName, settingsForm } from "@marunthagam/validation";
import { ADMIN_TILES, changedSettings, limitChanged, limitToField, settingFieldNames, settingsToForm, visibleTiles } from "@/features/settings/utils";

const groups: SettingGroup[] = [
  {
    code: "STOCK",
    label: "Stock",
    settings: [
      { key: "stock.near_expiry_days", type: "INTEGER", min: 1, max: 365, value: "90", defaultValue: "90" },
      { key: "stock.fefo_default", type: "BOOLEAN", value: "true", defaultValue: "true" },
    ],
  },
  { code: "PRINTING", label: "Printing", settings: [{ key: "invoice.paper_size", type: "LIST", options: [{ code: "A4" }, { code: "A5" }], value: undefined, defaultValue: "A4" }] },
];

describe("admin tiles", () => {
  const holds = (...codes: string[]) => (p: string) => codes.includes(p);

  it("shows a tile only with its view permission", () => {
    expect(visibleTiles(holds()).map((t) => t.label)).toEqual([]);
    expect(visibleTiles(holds("identity.user.view")).map((t) => t.label)).toEqual(["Users"]);
    expect(visibleTiles(holds("identity.role.view")).map((t) => t.label)).toEqual(["Roles", "Permissions"]);
    expect(visibleTiles(holds("tenancy.numbering.manage", "audit.log.view", "taxation.settings.manage")).map((t) => t.label)).toEqual(["Number series", "GST configuration", "Audit log"]);
    expect(visibleTiles(holds("imports.job.view")).map((t) => t.label)).toEqual(["Import centre"]);
  });

  it("links only to pages that exist, each with a trailing slash", () => {
    expect(ADMIN_TILES.map((t) => t.href)).toEqual(["/admin/users/", "/admin/roles/", "/admin/permissions/", "/admin/number-series/", "/admin/payment-modes/", "/admin/printing/", "/admin/notifications/", "/gst/settings/", "/admin/imports/", "/reports/audit/"]);
  });
});

describe("settings form values", () => {
  it("starts from the saved value, else the default, under dot-free names", () => {
    expect(settingsToForm(groups)).toEqual({ stock__near_expiry_days: "90", stock__fefo_default: "true", invoice__paper_size: "A4" });
    expect(settingFieldNames(groups)["stock.near_expiry_days"]).toBe(settingFieldName("stock.near_expiry_days"));
  });

  it("sends only the keys that changed, under their API keys", () => {
    const values = { ...settingsToForm(groups), stock__near_expiry_days: "60" };
    expect(changedSettings(groups, values)).toEqual({ "stock.near_expiry_days": "60" });
    expect(changedSettings(groups, settingsToForm(groups))).toEqual({});
    expect(changedSettings(groups, { ...settingsToForm(groups), stock__fefo_default: "false", invoice__paper_size: "A5" })).toEqual({ "stock.fefo_default": "false", "invoice.paper_size": "A5" });
  });

  it("validates each value against the limits the API sent", () => {
    const defs = groups.flatMap((g) => g.settings ?? []);
    const schema = settingsForm(defs);
    expect(schema.safeParse(settingsToForm(groups)).success).toBe(true);
    const bad = schema.safeParse({ ...settingsToForm(groups), stock__near_expiry_days: "400" });
    expect(bad.error?.issues[0]?.message).toBe("Enter a whole number from 1 to 365.");
  });
});

describe("discount limit changes", () => {
  it("shows no limit as empty", () => {
    expect(limitToField(null)).toBe("");
    expect(limitToField("10.00")).toBe("10.00");
  });

  it("compares by value, not by text", () => {
    expect(limitChanged("10.00", "10")).toBe(false);
    expect(limitChanged("10.00", "10.5")).toBe(true);
    expect(limitChanged(null, "")).toBe(false);
    expect(limitChanged(null, "0")).toBe(true);
    expect(limitChanged("10.00", " ")).toBe(true);
  });
});
