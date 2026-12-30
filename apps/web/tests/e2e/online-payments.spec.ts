import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Online payments (/finance/online-payments, POS-08) and the Razorpay webhook card, on the MSW mocks. Fake data only. */
test.describe("online payments", () => {
  test.beforeEach(async ({ page }) => {
    await signUpThroughForm(page);
  });

  test("money on no bill goes back once, after a confirmation", async ({ page }) => {
    await page.goto("/finance/online-payments/");
    await expect(page.getByRole("heading", { level: 1, name: "Online payments" })).toBeVisible();
    await page.getByRole("radio", { name: "On no bill" }).click();
    await expect(page.getByTestId("online-list").getByRole("button")).toHaveCount(1);
    await page.getByTestId("online-list").getByRole("button").click();
    await expect(page.getByTestId("online-payment")).toContainText("On no bill");
    await page.getByTestId("online-refund-amount").fill("150.001");
    await page.getByTestId("online-refund-send").click();
    await expect(page.getByText("Enter an amount with up to 2 decimals.")).toBeVisible();
    await expect(page.getByText("Say why the money goes back.")).toBeVisible();
    await page.getByTestId("online-refund-amount").fill("200");
    await page.getByTestId("online-refund-reason").fill("Customer left without the medicine");
    await page.getByTestId("online-refund-send").click();
    await page.getByRole("alertdialog").or(page.getByRole("dialog", { name: /back\?/ })).getByRole("button", { name: "Send back" }).click();
    await expect(page.getByText("Only ₹150.00 can go back.").first()).toBeVisible();
    await page.getByTestId("online-refund-amount").fill("150");
    await page.getByTestId("online-refund-send").click();
    const sent = page.waitForRequest((r) => r.url().endsWith("/refunds") && r.method() === "POST");
    await page.getByRole("dialog", { name: /back\?/ }).getByRole("button", { name: "Send back" }).click();
    const request = await sent;
    expect(request.postDataJSON()).toEqual({ amount: "150", reason: "Customer left without the medicine" });
    expect(request.headers()["idempotency-key"]).toBeTruthy();
    await expect(page.getByTestId("online-refunds")).toContainText("On its way");
    await expect(page.getByTestId("online-refund-form")).toHaveCount(0);
    await page.getByTestId("online-check").click();
    await expect(page.getByTestId("online-refunds")).toContainText("Sent back");
  });

  test("billed money goes back against its credit note", async ({ page }) => {
    await page.goto("/finance/online-payments/");
    await page.getByTestId("online-list").getByRole("button").filter({ hasText: "INV/26-27/000071" }).click();
    await expect(page.getByTestId("online-refund-for")).toContainText("CN/26-27/000004");
    await expect(page.getByTestId("online-refund-amount")).toHaveValue("112.00");
    await page.getByTestId("online-refund-reason").fill("One strip returned");
    await page.getByTestId("online-refund-send").click();
    await page.getByRole("dialog", { name: /back\?/ }).getByRole("button", { name: "Send back" }).click();
    await expect(page.getByTestId("online-refunds")).toContainText("CN/26-27/000004");
    // The rest of the bill has no return yet.
    await expect(page.getByTestId("online-needs-return")).toBeVisible();
  });

  test("the webhook address and secret are shown once", async ({ page }) => {
    await page.goto("/admin/integrations/");
    await expect(page.getByTestId("gateway-webhook")).toHaveCount(0);
    await page.evaluate(() => fetch("/api/v1/payment-gateway", { method: "PUT", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ keyId: "rzp_test_synthetic1", keySecret: "synthetic", enabled: true }) }));
    const card = page.getByTestId("integration-Payment links");
    await card.getByLabel("Key id").fill("rzp_test_synthetic1");
    await card.getByLabel("Key secret").fill("synthetic");
    await card.getByRole("button", { name: "Save keys" }).click();
    await page.getByTestId("gateway-webhook-make").click();
    await expect(page.getByTestId("gateway-webhook-url")).toContainText("/api/v1/public/payment-gateway/");
    await expect(page.getByTestId("gateway-webhook-secret")).toContainText("synthetic-secret-");
    await expect(page.getByTestId("gateway-webhook")).toContainText("Waiting for the first message");
  });
});
