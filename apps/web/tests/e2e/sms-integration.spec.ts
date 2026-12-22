import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** SMS integration (/admin/integrations/sms, NTF-04) on the MSW mocks: register a DLT template, switch SMS on with the sender and entity id, send a test. Fake data only. */
test.describe("SMS integration", () => {
  test("registers a template, switches SMS on and sends a test", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/integrations/sms/");
    await expect(page.getByRole("heading", { level: 1, name: "SMS integration" })).toBeVisible();
    await expect(page.getByTestId("sms-no-templates")).toBeVisible();

    // Switching on needs the header and entity id first.
    await page.getByTestId("sms-enabled").check();
    await page.getByTestId("sms-save").click();
    await expect(page.getByTestId("sms-error")).toBeVisible();

    await page.getByTestId("sms-template-new").click();
    await page.getByTestId("sms-template-save").click();
    await expect(page.getByRole("alert").first()).toBeVisible();
    await page.getByTestId("sms-purpose").click();
    await page.getByRole("option", { name: /in stock/ }).click();
    await page.getByTestId("sms-category").click();
    await page.getByRole("option", { name: "Service (implicit consent)" }).click();
    await page.getByTestId("sms-template-name").fill("Stock arrived");
    await page.getByTestId("sms-template-dlt").fill("1107160000000000001");
    await page.getByTestId("sms-template-body").fill("Dear customer, {#var#} is now available at {#var#}. Please visit us.");
    await page.getByTestId("sms-template-save").click();
    await expect(page.getByTestId("sms-templates")).toContainText("2 variables");

    await page.getByTestId("sms-sender").fill("menohq");
    await page.getByTestId("sms-entity").fill("1234567890123");
    await page.getByTestId("sms-save").click();
    await expect(page.getByTestId("sms-sender")).toHaveValue("MENOHQ");

    await page.getByTestId("sms-test-open").click();
    await page.getByTestId("sms-test-send").click();
    await expect(page.getByRole("alert").first()).toBeVisible();
    await page.getByTestId("sms-test-to").fill("9876543210");
    await page.getByTestId("sms-test-send").click();
    await expect(page.getByTestId("sms-test-sent")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page.getByTestId("sms-recent")).toContainText("******3210");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
