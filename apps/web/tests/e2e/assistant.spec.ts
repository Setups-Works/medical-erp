import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** The assistant (/assistant, /admin/assistant; AIA-01, AIA-08, AIA-10) on the MSW mocks: the notice and switch, a question answered with its figures in a table, and a request to change something refused. Fake data only. */
test.describe("assistant", () => {
  test("is off until the notice is accepted, then answers with figures and refuses changes", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/assistant/");
    await expect(page.getByTestId("assistant-off")).toBeVisible();
    await page.getByRole("link", { name: "Switch it on in settings" }).click();
    await expect(page.getByRole("heading", { level: 1, name: "Assistant settings" })).toBeVisible();
    await expect(page.getByTestId("ai-notice")).toContainText("your own shop");
    await page.getByTestId("ai-enabled").check();
    await page.getByTestId("ai-save").click();
    await expect(page.getByTestId("ai-settings")).toContainText("Read and accept the notice");
    await page.getByTestId("ai-accept").check();
    await page.getByTestId("ai-quota").fill("999");
    await page.getByTestId("ai-save").click();
    await expect(page.getByTestId("ai-settings")).toContainText("Choose from 1 to 50");
    await page.getByTestId("ai-quota").fill("20");
    await page.getByTestId("ai-save").click();
    await expect(page.getByTestId("ai-settings")).toContainText("Accepted on");
    await expect(page.getByTestId("ai-usage")).toContainText("Test Owner");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);

    // Through the page's own link: the mock keeps the switch in memory, so no full page load.
    await page.getByRole("link", { name: "Open the assistant" }).click();
    await page.getByTestId("assistant-send").click();
    await expect(page.getByTestId("assistant")).toContainText("Ask a question.");
    await page.getByTestId("assistant-input").fill("How were sales today?");
    await page.getByTestId("assistant-input").press("Enter");
    await expect(page.getByTestId("assistant-card")).toContainText("224.00");
    await expect(page.getByTestId("assistant-thread")).toContainText("Data used: Sales today");
    await page.getByTestId("assistant-input").fill("Cancel bill 12");
    await page.getByTestId("assistant-send").click();
    await expect(page.getByTestId("assistant-thread")).toContainText("I can only read your figures");
    await expect(page.getByRole("link", { name: "Open the dashboard" })).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
