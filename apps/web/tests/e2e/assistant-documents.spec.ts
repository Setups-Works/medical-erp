import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Assistant documents (/admin/assistant/documents; AIA-12) on the MSW mocks: off until the assistant and the search are on, then add, search, rename and remove. Fake data only. */
test.describe("assistant documents", () => {
  test("adds, searches, renames and removes a document once the search is on", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/assistant/documents/");
    await expect(page.getByRole("heading", { level: 1, name: "Assistant documents" })).toBeVisible();
    await page.getByRole("link", { name: "Assistant settings" }).last().click();
    await page.getByTestId("ai-accept").check();
    await page.getByTestId("ai-enabled").check();
    await page.getByTestId("ai-save").click();
    // Through the page's own link: the mock keeps the switch in memory, so no full page load.
    await page.getByRole("link", { name: "Documents it can search" }).click();
    // Saved on the server first, so the tick follows a moment after the click.
    await page.getByTestId("doc-switch").click();
    await expect(page.getByTestId("doc-switch")).toBeChecked();
    await page.getByTestId("doc-upload").click();
    await expect(page.getByTestId("doc-add")).toContainText("Choose a file");
    await page.getByTestId("doc-file").setInputFiles({ name: "returns.txt", mimeType: "text/plain", buffer: Buffer.from("Returns are accepted within 30 days.") });
    await page.getByTestId("doc-title").fill("Returns policy");
    await page.getByTestId("doc-upload").click();
    await expect(page.getByTestId("ai-documents")).toContainText("returns.txt");
    await page.getByTestId("doc-query").fill("returns");
    await page.getByTestId("doc-query").press("Enter");
    await expect(page.getByTestId("doc-search")).toContainText("Returns policy, page 1");
    await page.getByRole("button", { name: "Rename" }).first().click();
    await page.getByTestId("doc-rename").first().fill("Supplier returns");
    await page.getByTestId("doc-rename").first().press("Enter");
    await expect(page.getByTestId("ai-documents")).toContainText("Supplier returns");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
    await page.getByRole("button", { name: "Remove" }).first().click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByTestId("ai-documents")).toContainText("No documents yet.");
  });
});
