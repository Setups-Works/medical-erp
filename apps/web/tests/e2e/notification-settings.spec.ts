import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Notification settings (/admin/notifications, ADM-04) on the MSW mocks. Runs on the counter-pc and phone projects. */
test.describe("notification settings", () => {
  test("owner sees the alert rules and opens email settings", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/notifications/");
    await expect(page.getByRole("heading", { level: 1, name: "Notification settings" })).toBeVisible();
    await expect(page.getByTestId("alert-rule-list")).toBeVisible();

    const mine = page.getByTestId("my-alert-LOW_STOCK");
    await expect(mine).toBeChecked();
    await mine.click();
    await expect(mine).not.toBeChecked();

    const pharmacist = page.getByTestId("role-alert-NEAR_EXPIRY-PHARMACIST");
    await pharmacist.click();
    await expect(pharmacist).not.toBeChecked();

    // Channels: SMS can be switched on (local log provider); WhatsApp has no provider and stays off with its reason.
    await expect(page.getByTestId("channel-status-WHATSAPP")).toContainText("No WhatsApp provider");
    await expect(page.getByTestId("my-channel-LOW_STOCK-WHATSAPP")).toBeDisabled();
    const sms = page.getByTestId("my-channel-LOW_STOCK-SMS");
    await expect(sms).not.toBeChecked();
    await sms.click();
    await expect(sms).toBeChecked();
    const roleSms = page.getByTestId("role-channel-NEAR_EXPIRY-PHARMACIST-SMS");
    await roleSms.click();
    await expect(roleSms).toBeChecked();
    await roleSms.click();
    await expect(roleSms).not.toBeChecked();

    await page.getByTestId("email-settings-link").click();
    await expect(page).toHaveURL(/\/admin\/notifications\/email\/$/);
  });
});
