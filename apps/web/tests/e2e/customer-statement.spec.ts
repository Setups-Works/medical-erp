import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

const RETAILER = "00000000-0000-4000-8000-000000000b03";
const STATEMENT = `/masters/customers/statement/?id=${RETAILER}`;
const useMock = (page: Page, value: string) => page.evaluate((v) => sessionStorage.setItem("meno.mock.statement", v), value);

/**
 * Customer statement (/masters/customers/[id]/statement, PTY-13) on the MSW mocks: opened from the customer, shows what the
 * statement says, downloads the PDF, sends by email, explains why WhatsApp can't go until the party opted in, then can,
 * and lists what was sent. Fake data only.
 */
test.describe("customer statement", () => {
  test("opens from the customer, downloads the PDF and sends by email", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await page.getByRole("link", { name: "Example Medicals" }).click();
    await page.getByTestId("customer-statement-link").click();
    await expect(page.getByRole("heading", { level: 1, name: "Statement for Example Medicals" })).toBeVisible();
    await expect(page.getByTestId("statement-closing")).toContainText("Dr");
    const download = page.waitForEvent("download");
    await page.getByTestId("statement-download").click();
    expect((await download).suggestedFilename()).toBe("statement-customers.pdf");

    await expect(page.getByTestId("statement-blocked")).toContainText("hasn't agreed to WhatsApp");
    await expect(page.getByTestId("statement-send-whatsapp")).toBeDisabled();
    await page.getByTestId("statement-send-email").click();
    await expect(page.getByTestId("statement-sent-row")).toHaveCount(1);
    await expect(page.getByTestId("statement-sent-row")).toContainText("Email");
    await expect(page.getByTestId("statement-sent-row")).toContainText("a***@example.test");
  });

  test("WhatsApp goes once the party opted in; no email on record blocks email", async ({ page }) => {
    await signUpThroughForm(page);
    await useMock(page, "optin");
    await page.goto(STATEMENT);
    await page.getByTestId("statement-send-whatsapp").click();
    await expect(page.getByTestId("statement-sent-row")).toContainText("WhatsApp");
    await useMock(page, "nomail");
    await page.goto(STATEMENT);
    await expect(page.getByTestId("statement-send-email")).toBeDisabled();
    await expect(page.getByTestId("statement-blocked")).toContainText("no email address");
  });
});
