import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Wholesale invoice (/wholesale/invoices/[id]) on the MSW mocks: the combined distributor bill, dispatch details, charges and the e-invoice. Fake data only. */
test.describe("wholesale invoice", () => {
  test("the menu opens the wholesale invoices, and each opens its wholesale page", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.salesinvoices", "many"));
    await page.goto("/wholesale/invoices/");
    await expect(page.getByRole("heading", { level: 1, name: "Wholesale invoices" })).toBeVisible();
    const rows = page.locator('[data-testid="si-table"] tbody tr, [data-testid="si-row"]');
    await expect(rows).toHaveCount(10);
    await expect(rows.first()).toContainText("Example Retailers");
    await expect(page.getByTestId("si-open").first()).toHaveAttribute("href", /\/wholesale\/invoices\/detail\/\?id=/);
    await page.getByTestId("si-new").click();
    await expect(page).toHaveURL(/\/wholesale\/billing\/$/);
  });

  test("shows the combined bill, saves dispatch details and makes the e-invoice", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/invoices/detail?id=00000000-0000-4000-8000-0000000000b1");
    await expect(page.getByTestId("whi-combined")).toContainText("Less sales return");
    await expect(page.getByTestId("whi-combined")).toContainText("Add replacement");
    await expect(page.getByTestId("whi-net")).toContainText("728.00");
    await expect(page.getByTestId("whi-charges")).toContainText("Freight");
    await page.getByTestId("whi-dispatch-edit").click();
    await page.getByTestId("whi-vehicle").fill("!!");
    await page.getByTestId("whi-dispatch-save").click();
    await expect(page.getByTestId("whi-dispatch-form")).toContainText("Enter the vehicle number");
    await page.getByTestId("whi-vehicle").fill("tn 09 ab 1234");
    await page.getByTestId("whi-order-no").fill("PO-77");
    await page.getByTestId("whi-dispatch-save").click();
    await expect(page.getByTestId("whi-dispatch")).toContainText("TN 09 AB 1234");
    await page.getByTestId("whi-einvoice-make").click();
    await expect(page.getByTestId("whi-irn")).toContainText("aaaaaaaa");
    await page.getByTestId("whi-einvoice-cancel").click();
    await page.getByTestId("whi-cancel-confirm").click();
    await expect(page.getByTestId("whi-cancel-form")).toContainText("Choose why it is cancelled.");
    await page.getByTestId("whi-cancel-reason").click();
    await page.getByRole("option", { name: "Wrong details" }).click();
    await page.getByTestId("whi-cancel-remark").fill("Wrong address");
    await page.getByTestId("whi-cancel-confirm").click();
    await expect(page.getByTestId("whi-einvoice-cancelled")).toContainText("Wrong address");
    await expect(page.getByTestId("whi-einvoice-cancel")).toHaveCount(0);
  });
});
