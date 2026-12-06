import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Salesman management (/masters/salesmen, DOC-04) on the MSW mocks: the owner adds a salesman with commission, is told
 * when a code or a field is wrong, changes and deactivates, and adds a transporter, terms, a narration and a payment mode
 * on the other tabs. A billing operator gets the access notice. Runs on the counter-pc and phone projects. Fake data only.
 */
test.describe("salesmen and document masters", () => {
  test("owner manages salesmen and the other masters", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/salesmen/");
    await expect(page.getByRole("heading", { level: 1, name: "Salesman management" })).toBeVisible();
    await expect(page.getByText("No salesmen and agents yet.")).toBeVisible();

    await page.getByTestId("add-master").click();
    await page.getByTestId("master-save").click();
    await expect(page.getByText("Enter a code.")).toBeVisible();
    await expect(page.getByText("Enter a name.")).toBeVisible();
    await page.getByTestId("master-code").fill("rv1");
    await page.getByTestId("master-name").fill("Ravi Kumar");
    await page.getByTestId("master-mobile").fill("12345");
    await page.getByTestId("master-commission").fill("101");
    await page.getByTestId("master-save").click();
    await expect(page.getByText("Enter a 10-digit mobile number starting with 6, 7, 8 or 9.")).toBeVisible();
    await expect(page.getByText("Enter a percent from 0 to 100, with up to 2 decimals.")).toBeVisible();
    await page.getByTestId("master-mobile").fill("98765 43210");
    await page.getByTestId("master-commission").fill("2.5");
    await page.getByTestId("master-save").click();
    const row = page.getByTestId("master-row");
    await expect(row).toHaveCount(1);
    await expect(row).toContainText("RV1");
    await expect(row).toContainText("+91 98765 43210");
    await expect(row).toContainText("Commission 2.5%");

    // The same code is refused by the API's answer, shown under the field.
    await page.getByTestId("add-master").click();
    await page.getByTestId("master-code").fill("RV1");
    await page.getByTestId("master-name").fill("Someone else");
    await page.getByTestId("master-save").click();
    await expect(page.getByText("Another salesman or agent already has this code.")).toBeVisible();
    await page.keyboard.press("Escape");

    // Change, then make inactive: it leaves the Active filter.
    await page.getByRole("button", { name: "Edit Ravi Kumar" }).click();
    await page.getByTestId("master-commission").fill("3");
    await page.getByRole("checkbox", { name: "Active" }).uncheck();
    await page.getByTestId("master-save").click();
    await expect(page.getByText("No salesmen and agents yet.")).toBeHidden();
    await expect(page.getByTestId("master-row")).toHaveCount(0);
    await page.getByRole("radio", { name: "All" }).click();
    await expect(page.getByTestId("master-row")).toContainText("Inactive");
    await expect(page.getByTestId("master-row")).toContainText("Commission 3%");

    // The other masters.
    await page.getByTestId("tab-transporters").click();
    await page.getByTestId("add-master").click();
    await page.getByTestId("master-name").fill("Speed Cargo");
    await page.getByTestId("master-gstin").fill("33ABCDE1234F1Z8");
    await page.getByTestId("master-save").click();
    await expect(page.getByText("This GSTIN has a typing mistake: the last character doesn't match.")).toBeVisible();
    await page.getByTestId("master-gstin").fill("33ABCDE1234F1Z7");
    await page.getByTestId("master-save").click();
    await expect(page.getByTestId("master-row")).toContainText("Speed Cargo");

    await page.getByTestId("tab-terms-and-conditions").click();
    await page.getByTestId("add-master").click();
    await page.getByTestId("master-name").fill("Return policy");
    await page.getByTestId("master-save").click();
    await expect(page.getByText("Enter the terms.")).toBeVisible();
    await page.getByTestId("master-body").fill("Expiry returns within 90 days.");
    await page.getByTestId("master-save").click();
    await expect(page.getByTestId("master-row")).toContainText("Expiry returns within 90 days.");

    await page.getByTestId("tab-narrations").click();
    await page.getByTestId("add-master").click();
    await page.getByTestId("master-name").fill("Being goods sold on credit");
    await page.getByTestId("master-save").click();
    await expect(page.getByTestId("master-row")).toHaveCount(1);

    await page.getByTestId("tab-payment-modes").click();
    await expect(page.getByText("No payment modes yet.")).toBeVisible();
    await page.getByTestId("add-master").click();
    await page.getByTestId("master-code").fill("upi");
    await page.getByTestId("master-name").fill("UPI");
    await page.getByTestId("master-save").click();
    await expect(page.getByTestId("master-row")).toContainText("UPI");
  });

  test("a billing operator gets the access notice", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/invite?token=demo-invite");
    await page.getByLabel("Your name").fill("Test Cashier");
    await page.getByLabel("Mobile").fill("9876543299");
    await page.getByLabel(/^Password/).fill("e2e-pass-12345");
    await page.getByLabel("Type it again").fill("e2e-pass-12345");
    await page.getByRole("button", { name: "Join and sign in" }).click();
    await expect(page).toHaveURL(/\/dashboard\/$/);
    await page.goto("/masters/salesmen/");
    await expect(page.getByTestId("masters-denied")).toBeVisible();
    await expect(page.getByTestId("add-master")).toHaveCount(0);
  });
});
