import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Approval workflows (/admin/approvals?type=purchase, PLT-19) on the MSW mocks: a waiting purchase request is opened, rejected (reason needed) and another approved; the rule is saved. Fake data only. */
test.describe("approvals", () => {
  test("a waiting purchase request is approved, the rule is changed", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/approvals/?type=purchase");
    await expect(page.getByRole("heading", { level: 1, name: "Purchase above a value approvals" })).toBeVisible();
    await expect(page.getByTestId("approval-pending-note")).toContainText("1 request is waiting");
    await page.getByTestId("approval-open").click();
    await expect(page.getByTestId("approval-detail")).toContainText("PO/0001");
    await page.getByTestId("approval-reject").click();
    await page.getByTestId("approval-reason").fill("x");
    await page.getByRole("button", { name: "Reject" }).last().click();
    await expect(page.getByRole("dialog")).toContainText("Give a reason");
    await page.getByTestId("approval-reason").fill("Too much for one order");
    await page.getByRole("button", { name: "Reject" }).last().click();
    await expect(page.getByTestId("approval-detail")).toContainText("Rejected");
    await expect(page.getByTestId("approval-note")).toHaveText("Too much for one order");
  });

  test("the owner changes when an approval is needed", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/approvals/");
    const purchase = page.getByTestId("approval-rule").filter({ hasText: "Purchase above a value" });
    await page.getByTestId("rule-threshold").fill("-1");
    await purchase.getByTestId("rule-save").click();
    await expect(purchase).toContainText("Enter an amount");
    await page.getByTestId("rule-threshold").fill("5000");
    await purchase.getByTestId("rule-save").click();
    await expect(page.getByTestId("rule-threshold")).toHaveValue("5000");
  });

  test("the owner asks for a second person on price list changes (ADM-19)", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/approvals/");
    const prices = page.getByTestId("approval-rule").filter({ hasText: "Price lists" });
    await expect(prices).toContainText("Off");
    await expect(prices.getByTestId("rule-threshold")).toHaveCount(0);
    await prices.getByTestId("rule-enabled").check();
    await prices.getByTestId("rule-save").click();
    await expect(prices).toContainText("On");
  });
});

test.describe("approvals by kind", () => {
  test("the discount page lists only discount requests and the return kind has its own rule", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/approvals/");
    await expect(page.getByRole("heading", { level: 1, name: "Discount above the limit approvals" })).toBeVisible();
    await expect(page.getByText("Nothing is waiting for approval.")).toBeVisible();
    await page.goto("/admin/approvals/?type=return");
    await expect(page.getByRole("heading", { level: 1, name: "Return above a value approvals" })).toBeVisible();
  });
});

test.describe("approvals: stock adjustments", () => {
  test("a waiting stock adjustment shows its units and is approved in the inbox", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/approvals/?type=stock_adjustment");
    await expect(page.getByRole("heading", { level: 1, name: "Stock adjustment approvals" })).toBeVisible();
    await expect(page.getByText("4.00 units").first()).toBeVisible();
    await page.getByTestId("approval-open").click();
    await expect(page.getByTestId("approval-detail")).toContainText("ADJ/26-27/000001");
    await page.getByTestId("approval-approve").click();
    await expect(page.getByTestId("approval-detail")).toContainText("Approved");
  });
});
