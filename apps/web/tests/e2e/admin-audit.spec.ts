import { expect, test } from "@playwright/test";
import { OWNER, signUpThroughForm } from "./fixtures";

/**
 * Audit logs (/admin/audit, PLT-12) on the MSW mocks: the same trail as the audit report, under Administration, with a
 * filter for the area of the product. The mock builds a few synthetic entries from the mock tenant's people.
 */
test.describe("audit logs", () => {
  test("owner filters the trail by area and reads before and after", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/audit/");
    await expect(page.getByRole("heading", { name: "Audit logs" })).toBeVisible();
    const list = page.getByTestId("audit-list");
    await expect(list.getByText(`${OWNER.name} signed in`)).toBeVisible();
    await expect(list.getByRole("listitem")).toHaveCount(4);

    await page.getByRole("combobox", { name: "Area" }).click();
    await page.getByRole("option", { name: "Business set-up" }).click();
    await expect(list.getByRole("listitem")).toHaveCount(3);
    await expect(list.getByText(`${OWNER.name} signed in`)).toBeHidden();

    await list.getByText("Changed 1 setting").click();
    const entry = page.getByTestId("audit-entry");
    await expect(entry.getByRole("row", { name: /Stock near expiry days.*90.*60/ })).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(entry).toBeHidden();

    await page.getByRole("combobox", { name: "Area" }).click();
    await page.getByRole("option", { name: "People and access" }).click();
    await expect(list.getByRole("listitem")).toHaveCount(1);
    await page.getByRole("button", { name: "Clear filters" }).click();
    await expect(list.getByRole("listitem")).toHaveCount(4);
  });

  test("owner verifies the records, and a broken chain is named", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/audit/");
    await page.getByRole("tab", { name: "Verify records" }).click();
    const panel = page.getByTestId("audit-integrity");
    await expect(panel.getByText("Signed anchors")).toBeVisible();
    await page.getByTestId("audit-verify").click();
    await expect(page.getByTestId("audit-verify-result").getByText(/entries are intact/)).toBeVisible();

    await page.evaluate(() => sessionStorage.setItem("meno.mock.audit.chain", "broken"));
    await page.getByTestId("audit-verify").click();
    await expect(page.getByTestId("audit-verify-result").getByText("Entry 2 was changed after it was written.")).toBeVisible();
  });

  test("owner downloads the log as CSV", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/audit/");
    await page.getByRole("tab", { name: "Download" }).click();
    const download = page.waitForEvent("download");
    await page.getByTestId("audit-download").click();
    expect((await download).suggestedFilename()).toBe("audit-log.csv");
    await expect(page.getByText("Downloaded audit-log.csv.")).toBeVisible();
  });

  test("owner adds a stream, sees its secret once, renews it and removes it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/audit/");
    await page.getByRole("tab", { name: "Stream" }).click();
    await expect(page.getByText("No streams yet.")).toBeVisible();

    await page.getByTestId("audit-stream-add").click();
    await page.getByTestId("audit-stream-save").click();
    await expect(page.getByText("Enter a name for this stream.")).toBeVisible();
    await page.getByLabel("Name").fill("Security team SIEM");
    await page.getByLabel("Address").fill("siem.example.com");
    await page.getByTestId("audit-stream-save").click();
    await expect(page.getByText("Enter a full web address, like https://siem.example.com/hooks/meno.")).toBeVisible();
    await page.getByLabel("Address").fill("https://siem.example.com/hooks/meno");
    await page.getByTestId("audit-stream-save").click();

    await expect(page.getByTestId("audit-stream-secret")).toContainText("whsec_");
    const row = page.getByTestId("audit-stream").filter({ hasText: "Security team SIEM" });
    await expect(row).toBeVisible();

    await row.getByRole("button", { name: "New secret" }).click();
    await page.getByRole("button", { name: "Make new secret" }).click();
    await expect(page.getByTestId("audit-stream-secret")).toContainText("whsec_cd34");

    await row.getByRole("button", { name: "Remove" }).click();
    await page.getByRole("dialog").getByRole("button", { name: "Remove" }).click();
    await expect(page.getByText("No streams yet.")).toBeVisible();
  });
});
