import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Layout guard for every built workspace screen (DESIGN_LANGUAGE §5, root AGENTS.md §6): at the counter PC width
 * (1280 px, project "counter-pc") and on a 375 px phone ("phone" project, narrowed here), in Light and Dark, nothing
 * scrolls sideways, the page has its heading, and the keyboard reaches a control. Screenshots are attached to the
 * report so a reviewer sees each screen in both schemes without running it. Runs on the MSW mocks like every E2E test.
 *
 * Add a route here when a new screen ships.
 */
const ROUTES = ["/dashboard/", "/dashboard/inventory/", "/dashboard/wholesale/", "/dashboard/finance/", "/inventory/stock/", "/inventory/movements/", "/inventory/expiry/", "/inventory/adjustments/", "/inventory/adjustments/new/", "/inventory/racks/", "/masters/batch-categories/", "/inventory/low-stock/", "/inventory/valuation/", "/inventory/reconciliation/", "/purchase/", "/admin/users/", "/admin/roles/", "/admin/permissions/", "/admin/number-series/", "/admin/imports/", "/gst/settings/", "/gst/hsn-summary/", "/reports/audit/", "/masters/items/", "/masters/items/discontinued/", "/masters/items/export/", "/masters/items/merge/", "/masters/items/history/?id=00000000-0000-7000-8000-000000000006", "/masters/categories/", "/masters/salts/", "/masters/brands/", "/masters/manufacturers/", "/masters/schedules/", "/masters/units/", "/masters/bulk-update/", "/masters/suppliers/", "/masters/suppliers/detail/?id=00000000-0000-4000-8000-000000000a01", "/masters/customers/", "/masters/customer-groups/", "/masters/customers/detail/?id=00000000-0000-4000-8000-000000000b03", "/reports/purchase/", "/reports/", "/reports/sales/items/", "/reports/sales/batches/", "/reports/discounts/", "/admin/payment-modes/", "/admin/printing/", "/admin/notifications/", "/purchase/verification/", "/purchase/pending/", "/purchase/orders/", "/purchase/orders/new/", "/purchase/orders/detail/?id=00000000-0000-4000-8000-000000000c01", "/purchase/invoices/", "/sales/invoices/", "/sales/invoices/detail/?id=00000000-0000-4000-8000-000000010001", "/purchase/grn/", "/purchase/grn/new/", "/purchase/import/", "/purchase/returns/new/?type=expiry", "/purchase/returns/new/?type=damage", "/sales/returns/", "/sales/returns/new/", "/sales/returns/detail/?id=00000000-0000-4000-8000-000000030001", "/sales/credit-notes/", "/returns/inspection/", "/sales/pos/held/", "/compliance/ceiling-prices/", "/compliance/banned-drugs/", "/compliance/pharmacists/", "/masters/barcodes/", "/masters/items/bundles/", "/inventory/reorder/"];
const ROUTES = ["/dashboard/", "/dashboard/inventory/", "/dashboard/wholesale/", "/dashboard/finance/", "/inventory/stock/", "/inventory/movements/", "/inventory/expiry/", "/inventory/adjustments/", "/inventory/adjustments/new/", "/inventory/racks/", "/masters/batch-categories/", "/inventory/low-stock/", "/inventory/valuation/", "/inventory/reconciliation/", "/purchase/", "/admin/users/", "/admin/roles/", "/admin/permissions/", "/admin/number-series/", "/admin/imports/", "/gst/settings/", "/gst/hsn-summary/", "/reports/audit/", "/masters/items/", "/masters/items/discontinued/", "/masters/items/export/", "/masters/items/merge/", "/masters/items/history/?id=00000000-0000-7000-8000-000000000006", "/masters/categories/", "/masters/salts/", "/masters/brands/", "/masters/manufacturers/", "/masters/schedules/", "/masters/units/", "/masters/bulk-update/", "/masters/suppliers/", "/masters/suppliers/detail/?id=00000000-0000-4000-8000-000000000a01", "/masters/customers/", "/masters/customer-groups/", "/masters/customers/detail/?id=00000000-0000-4000-8000-000000000b03", "/reports/purchase/", "/reports/", "/reports/sales/items/", "/reports/sales/batches/", "/reports/discounts/", "/admin/payment-modes/", "/admin/printing/", "/admin/notifications/", "/purchase/verification/", "/purchase/pending/", "/purchase/orders/", "/purchase/orders/new/", "/purchase/orders/detail/?id=00000000-0000-4000-8000-000000000c01", "/purchase/invoices/", "/sales/invoices/", "/sales/invoices/detail/?id=00000000-0000-4000-8000-000000010001", "/purchase/grn/", "/purchase/grn/new/", "/purchase/import/", "/purchase/returns/new/?type=expiry", "/purchase/returns/new/?type=damage", "/sales/returns/", "/sales/returns/new/", "/sales/returns/detail/?id=00000000-0000-4000-8000-000000030001", "/sales/credit-notes/", "/returns/inspection/", "/sales/pos/held/", "/compliance/ceiling-prices/", "/compliance/banned-drugs/", "/compliance/registers/h1/", "/masters/barcodes/", "/masters/items/bundles/", "/inventory/reorder/"];
const ROUTES = ["/dashboard/", "/dashboard/inventory/", "/dashboard/wholesale/", "/dashboard/finance/", "/inventory/stock/", "/inventory/movements/", "/inventory/expiry/", "/inventory/adjustments/", "/inventory/adjustments/new/", "/inventory/racks/", "/masters/batch-categories/", "/inventory/low-stock/", "/inventory/valuation/", "/inventory/reconciliation/", "/purchase/", "/admin/users/", "/admin/roles/", "/admin/permissions/", "/admin/number-series/", "/admin/imports/", "/gst/settings/", "/gst/hsn-summary/", "/reports/audit/", "/masters/items/", "/masters/items/discontinued/", "/masters/items/export/", "/masters/items/merge/", "/masters/items/history/?id=00000000-0000-7000-8000-000000000006", "/masters/categories/", "/masters/salts/", "/masters/brands/", "/masters/manufacturers/", "/masters/schedules/", "/masters/units/", "/masters/bulk-update/", "/masters/suppliers/", "/masters/suppliers/detail/?id=00000000-0000-4000-8000-000000000a01", "/masters/customers/", "/masters/customer-groups/", "/masters/customers/detail/?id=00000000-0000-4000-8000-000000000b03", "/reports/purchase/", "/reports/", "/reports/sales/items/", "/reports/sales/batches/", "/reports/discounts/", "/admin/payment-modes/", "/admin/printing/", "/admin/notifications/", "/purchase/verification/", "/purchase/pending/", "/purchase/orders/", "/purchase/orders/new/", "/purchase/orders/detail/?id=00000000-0000-4000-8000-000000000c01", "/purchase/invoices/", "/sales/invoices/", "/sales/invoices/detail/?id=00000000-0000-4000-8000-000000010001", "/purchase/grn/", "/purchase/grn/new/", "/purchase/import/", "/purchase/returns/new/?type=expiry", "/purchase/returns/new/?type=damage", "/sales/returns/", "/sales/returns/new/", "/sales/returns/detail/?id=00000000-0000-4000-8000-000000030001", "/sales/credit-notes/", "/returns/inspection/", "/sales/pos/held/", "/compliance/ceiling-prices/", "/compliance/banned-drugs/", "/compliance/alerts/", "/masters/barcodes/", "/masters/items/bundles/", "/inventory/reorder/", "/sales/pos/"];
const SCHEMES = ["light", "dark"] as const;

test.describe("layout at 1280 px and 375 px, Light and Dark", () => {
  test("built screens fit, have a heading and are keyboard reachable", async ({ page }, testInfo) => {
    // Grows with the route list: every screen is opened twice (Light, Dark) and screenshotted, so a fixed limit
    // started failing on the phone project as screens were added.
    test.setTimeout(30_000 + ROUTES.length * SCHEMES.length * 6_000);
    if (testInfo.project.name === "phone") await page.setViewportSize({ width: 375, height: 812 });
    await signUpThroughForm(page);

    for (const route of ROUTES) {
      for (const scheme of SCHEMES) {
        await page.goto(route);
        await page.evaluate((dark) => document.documentElement.classList.toggle("dark", dark), scheme === "dark");
        await expect(page.getByRole("heading", { level: 1 })).toBeVisible();
        // Let lists and skeletons settle before measuring.
        await page.waitForLoadState("networkidle");

        const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
        expect(overflow, `${route} (${scheme}) scrolls sideways by ${overflow}px`).toBeLessThanOrEqual(1);

        await page.keyboard.press("Tab");
        const focused = await page.evaluate(() => document.activeElement?.tagName ?? "BODY");
        expect(focused, `${route} (${scheme}): Tab reaches nothing`).not.toBe("BODY");

        await testInfo.attach(`${route.replaceAll("/", "_")}${scheme}-${testInfo.project.name}.png`, {
          body: await page.screenshot({ fullPage: true }),
          contentType: "image/png",
        });
      }
    }
  });
});
