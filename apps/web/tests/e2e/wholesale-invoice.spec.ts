import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Wholesale invoice (/wholesale/invoices/[id]) on the MSW mocks: the combined distributor bill, dispatch details, charges and the e-invoice. Fake data only. */
test.describe("wholesale invoice", () => {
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
  });
});
