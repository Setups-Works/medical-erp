import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Payment settings (/admin/payment-modes, ADM-02) on the MSW mocks. Runs on the counter-pc and phone projects. Fake data only. */
test.describe("payment settings", () => {
  test("owner sets the UPI ID and adds a payment mode", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/payment-modes/");
    await expect(page.getByRole("heading", { level: 1, name: "Payment settings" })).toBeVisible();

    await page.getByTestId("upi-input").fill("not-a-upi");
    await page.getByTestId("upi-save").click();
    await expect(page.getByText("Enter a UPI ID like name@bank.")).toBeVisible();
    await page.getByTestId("upi-input").fill("shop@bank");
    await page.getByTestId("upi-input").press("Enter");
    await expect(page.getByText("Saved.")).toBeVisible();

    await expect(page.getByText("No payment modes yet.")).toBeVisible();
    await page.getByTestId("add-master").click();
    await page.getByTestId("master-code").fill("cash");
    await page.getByTestId("master-name").fill("Cash");
    await page.getByTestId("master-save").click();
    await expect(page.getByTestId("master-row")).toContainText("CASH");
  });

  test("an IFSC shows its bank, branch and address; an unknown one asks for them", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/payment-modes/");
    await page.getByTestId("add-bank").click();
    await page.getByTestId("bank-ifsc").fill("kkbk0000469");
    await expect(page.getByTestId("ifsc-lookup")).toContainText("Kotak Mahindra Bank, ANNA NAGAR");
    await expect(page.getByTestId("ifsc-lookup")).toContainText("CHENNAI 600040");
    await expect(page.getByTestId("bank-name")).toHaveCount(0);

    await page.getByTestId("bank-ifsc").fill("ZZZZ0000000");
    await expect(page.getByText("know this IFSC")).toBeVisible();
    await expect(page.getByTestId("bank-name")).toBeVisible();
    await expect(page.getByTestId("bank-branch")).toBeVisible();
  });

  test("owner adds a bank account; only the last four digits show", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/payment-modes/");
    await expect(page.getByText("No bank accounts yet.")).toBeVisible();

    await page.getByTestId("add-bank").click();
    await page.getByTestId("bank-holder").fill("Sri Medicals");
    await page.getByTestId("bank-ifsc").fill("hdfc0001234");
    await expect(page.getByText("HDFC Bank, Anna Nagar")).toBeVisible();
    await page.getByTestId("bank-number").fill("123456789012");
    await page.getByTestId("bank-confirm").fill("123456789013");
    await page.getByTestId("bank-save").click();
    await expect(page.getByText("The two account numbers don't match.")).toBeVisible();
    await page.getByTestId("bank-confirm").fill("123456789012");
    await page.getByTestId("bank-save").click();

    const row = page.getByTestId("bank-row");
    await expect(row).toContainText("ending 9012");
    await expect(page.locator("body")).not.toContainText("123456789012");

    await page.getByTestId("bank-edit").click();
    await page.getByRole("checkbox").uncheck();
    await page.getByTestId("bank-save").click();
    await expect(row).toContainText("Switched off");
  });
});

test.describe("card machines", () => {
  test("owner adds a machine, a card number is refused, and it can be switched off", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/payment-modes/");
    await expect(page.getByText("No card machines yet.")).toBeVisible();
    await page.getByTestId("add-terminal").click();
    await page.getByTestId("terminal-name").fill("Front desk");
    await page.getByTestId("terminal-code").fill("A-1");
    await page.getByTestId("terminal-save").click();
    await expect(page.getByText("Never a card number.")).toBeVisible();
    await page.getByTestId("terminal-code").fill("ab12cd34");
    await page.getByTestId("terminal-save").click();
    const row = page.getByTestId("terminal-row");
    await expect(row).toContainText("Front desk");
    await expect(row).toContainText("AB12CD34");

    await page.getByTestId("add-terminal").click();
    await page.getByTestId("terminal-name").fill("front desk");
    await page.getByTestId("terminal-save").click();
    await expect(page.getByText("This branch already has a card machine with this name.")).toBeVisible();
    await page.getByRole("button", { name: "Cancel" }).click();

    await page.getByTestId("terminal-edit").click();
    await page.getByLabel("In use at the counter").uncheck();
    await page.getByTestId("terminal-save").click();
    await expect(row).toContainText("Switched off");
  });
});
