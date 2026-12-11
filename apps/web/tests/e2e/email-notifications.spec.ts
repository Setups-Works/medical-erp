import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Email notification settings (NTF-02) on the MSW mocks. Runs on the counter-pc and phone projects. */
test.describe("email notifications", () => {
  test("owner switches email on, chooses kinds and saves", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/notifications/email/");
    await expect(page.getByRole("heading", { level: 1, name: "Email notifications" })).toBeVisible();
    await expect(page.getByTestId("email-server-missing")).toBeVisible();
    await expect(page.getByTestId("email-enabled")).not.toBeChecked();
    await expect(page.getByTestId("email-kind-invoices")).toBeDisabled();

    await page.getByTestId("email-enabled").check();
    await page.getByTestId("email-kind-reports").uncheck();
    await page.getByTestId("email-sender-name").fill("Green Cross Pharmacy");
    await page.getByTestId("email-reply-to").fill("Billing@GreenCross.test");
    await page.getByTestId("email-save").click();
    await expect(page.getByRole("status").filter({ hasText: "Saved" })).toBeVisible();
    await expect(page.getByTestId("email-reply-to")).toHaveValue("billing@greencross.test");
    await expect(page.getByTestId("email-kind-reports")).not.toBeChecked();
    await expect(page.getByTestId("email-kind-alerts")).toBeChecked();
  });

  test("bad sender name and address are said plainly and nothing is saved", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/notifications/email/");
    await page.getByTestId("email-sender-name").fill("Shop <x@y.test>");
    await page.getByTestId("email-reply-to").fill("not-an-email");
    await page.getByTestId("email-save").click();
    await expect(page.getByText("Enter a valid email address.")).toBeVisible();
    await expect(page.getByText(/Enter a name of 2 to 60 letters or numbers/)).toBeVisible();
    await expect(page.getByRole("status").filter({ hasText: "Saved" })).toHaveCount(0);
  });

  test("a test email is checked, sent, and the missing mail server is said honestly", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/notifications/email/");
    await page.getByTestId("email-test-send").click();
    await expect(page.getByText("Enter an email address.")).toBeVisible();
    await page.getByTestId("email-test-to").fill("owner@shop.test");
    await page.getByTestId("email-test-send").click();
    await expect(page.getByTestId("email-test-result")).toContainText("no mail server");
    await page.getByTestId("email-test-send").click();
    await expect(page.getByText("A test email was just sent.")).toBeVisible();
  });

  test("the keyboard reaches a control on the page", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/notifications/email/");
    await expect(page.getByTestId("email-notifications")).toBeVisible();
    await page.keyboard.press("Tab");
    const focused = await page.evaluate(() => document.activeElement?.tagName ?? "BODY");
    expect(focused).not.toBe("BODY");
  });
});
