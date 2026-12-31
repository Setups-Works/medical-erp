import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Indents (/purchase/indents, PUR-20) on the MSW mocks: an outlet raises an indent from its min / max levels, sends it, head
 * office sees the open line, sends it from the warehouse, declines another, and the outlet receives the transfer; the status
 * per outlet follows. Fake data only; the flow mirrors lib/mocks/handlers.ts.
 */
test.describe("indents", () => {
  test("raise from min / max, send, head office sends from the warehouse, the outlet receives it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/indents/");
    await expect(page.getByRole("heading", { level: 1, name: "Indents" })).toBeVisible();
    await expect(page.getByText("No indents yet.")).toBeVisible();

    await page.getByTestId("new-indent").click();
    await page.getByRole("combobox", { name: "Outlet" }).click();
    await page.getByRole("option", { name: /Outlet A/ }).click();
    await page.getByTestId("indent-fill-minmax").click();
    await expect(page.getByTestId("indent-line")).toHaveCount(1);
    await expect(page.getByTestId("indent-qty-0")).toHaveValue("46");
    await page.getByTestId("indent-save").click();
    await expect(page.getByTestId("indent-detail")).toContainText("Draft");
    await page.getByTestId("indent-submit").click();
    await expect(page.getByTestId("indent-detail")).toContainText("With head office");
    await page.keyboard.press("Escape");

    await expect(page.getByTestId("outlet-card")).toContainText("With head office 1");
    await page.getByTestId("indent-tabs").getByRole("radio", { name: "Head office" }).click();
    await expect(page.getByTestId("consolidated-item")).toContainText("Paracetamol 500");
    await expect(page.getByTestId("item-total")).toHaveText("46");
    await page.getByTestId("consolidated-outlet").getByRole("checkbox").check();
    await page.getByTestId("send-lines").click();
    await page.getByTestId("send-submit").click();
    await expect(page.getByText("Nothing is waiting for head office.")).toBeVisible();

    await page.getByTestId("indent-tabs").getByRole("radio", { name: "Indents" }).click();
    await page.getByTestId("indent-open").click();
    await expect(page.getByTestId("indent-line-outcome")).toContainText("in transit");
    await page.getByTestId("indent-receive").click();
    await expect(page.getByTestId("indent-line-outcome")).toContainText("received");
    await expect(page.getByTestId("indent-detail")).toContainText("Fulfilled");
  });

  test("head office declines a line with a reason the outlet sees", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/indents/");
    await page.getByTestId("new-indent").click();
    await page.getByRole("combobox", { name: "Outlet" }).click();
    await page.getByRole("option", { name: /Outlet A/ }).click();
    await page.getByTestId("indent-fill-minmax").click();
    await page.getByTestId("indent-save").click();
    await page.getByTestId("indent-submit").click();
    await page.keyboard.press("Escape");
    await page.getByTestId("indent-tabs").getByRole("radio", { name: "Head office" }).click();
    await page.getByTestId("decline-line").click();
    await page.getByTestId("decline-reason").fill("x");
    await page.getByTestId("decline-submit").click();
    await expect(page.getByTestId("decline-form")).toContainText("Give a reason");
    await page.getByTestId("decline-reason").fill("Out of stock at the warehouse");
    await page.getByTestId("decline-submit").click();
    await page.getByTestId("indent-tabs").getByRole("radio", { name: "Indents" }).click();
    await page.getByTestId("indent-open").click();
    await expect(page.getByTestId("indent-line-outcome")).toContainText("Declined: Out of stock at the warehouse");
    await expect(page.getByTestId("indent-detail")).toContainText("Closed");
  });
});
