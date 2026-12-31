import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Delivery challans (DOC-01) and the dispatch register (WHS-05, WHS-20) on the MSW mocks: an order is created and
 * confirmed through the sales order screens, packed partly and then in full (the quantity left drops, an over-pack is
 * refused), dispatched with a vehicle, given its L.R. number later, delivered with who received it, a packed challan
 * cancelled (its quantity returns), the dispatch register's stages, a stale answer, numbering not set up and a failed
 * load. Customers and medicines are synthetic.
 */
const setFlag = (page: Page, value: string | null) => page.evaluate((v) => (v === null ? sessionStorage.removeItem("meno.mock.challans") : sessionStorage.setItem("meno.mock.challans", v)), value);

/** Creates and confirms a sales order of 10 (qty 10 at 100) and leaves the browser on the challans page. */
async function confirmedOrder(page: Page) {
  await page.goto("/sales/orders/new/");
  await page.getByTestId("so-customer-picker-results").getByRole("button", { name: /Example Medicals/ }).click();
  await page.getByRole("combobox", { name: /Came in by/ }).click();
  await page.getByRole("option", { name: "Phone" }).click();
  // The closing list hands the focus back to its box; typing before that would lose the focus halfway.
  await expect(page.getByRole("combobox", { name: /Came in by/ })).toBeFocused();
  await page.getByTestId("so-start").click();
  await page.getByTestId("so-medicine-picker-search").fill("amox");
  await page.getByTestId("so-medicine-picker-results").getByRole("button", { name: /Amoxycillin 500 Capsule/ }).click();
  await page.getByTestId("so-qty").first().fill("10");
  await page.getByTestId("so-rate").first().fill("10");
  await page.getByTestId("so-discount").first().fill("");
  await page.getByRole("button", { name: "Save order" }).click();
  await expect(page).toHaveURL(/\/sales\/orders\/$/);
  await page.getByTestId("so-confirm").first().click();
  await page.getByRole("button", { name: "Confirm order" }).click();
  await expect(page.getByText(/confirmed\./)).toBeVisible();
}

async function pack(page: Page, quantity: string) {
  await page.goto("/sales/challans/new/");
  await page.getByRole("combobox", { name: /Sales order/ }).click();
  await page.getByRole("option").first().click();
  await page.getByTestId("dc-start").click();
  await expect(page.getByTestId("dc-lines")).toBeVisible();
  await page.getByTestId("dc-qty-0").fill(quantity);
  await page.getByRole("button", { name: "Save challan" }).click();
  await expect(page).toHaveURL(/\/sales\/challans\/$/);
}

test.describe("delivery challans and dispatch", () => {
  test("an empty list says so and offers a new challan", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/challans/");
    await expect(page.getByRole("heading", { level: 1, name: "Delivery challans" })).toBeVisible();
    await expect(page.getByText("No delivery challans yet.")).toBeVisible();
    await expect(page.getByTestId("dc-not-built")).toContainText("Dispatch checking");
    await page.getByTestId("dc-new").click();
    await expect(page).toHaveURL(/\/sales\/challans\/new\/$/);
    await expect(page.getByTestId("dc-form")).toBeVisible();
  });

  test("pack part of an order, then the rest, dispatch, add the L.R., deliver", async ({ page }) => {
    await signUpThroughForm(page);
    await confirmedOrder(page);
    await pack(page, "6");
    await expect(page.getByTestId("dc-open").first()).toContainText("DC/");

    // 4 are left: packing 5 is refused with the quantity left, 4 works.
    await page.goto("/sales/challans/new/");
    await page.getByRole("combobox", { name: /Sales order/ }).click();
    await page.getByRole("option").first().click();
    await page.getByTestId("dc-start").click();
    await expect(page.getByTestId("dc-qty-0")).toHaveValue("4");
    await page.getByTestId("dc-qty-0").fill("5");
    await page.getByRole("button", { name: "Save challan" }).click();
    await expect(page.getByText(/only 4\.000 is left/)).toBeVisible();
    await page.getByTestId("dc-qty-0").fill("4");
    await page.getByRole("button", { name: "Save challan" }).click();
    await expect(page).toHaveURL(/\/sales\/challans\/$/);

    // The dispatch register starts on what is waiting to go.
    await page.goto("/wholesale/dispatch/");
    await expect(page.getByRole("heading", { level: 1, name: "Dispatch" })).toBeVisible();
    await expect(page.getByTestId("dc-row").or(page.getByRole("row")).filter({ hasText: "Packed" }).first()).toBeVisible();
    await page.getByTestId("dc-dispatch").first().click();
    await page.getByTestId("dc-vehicle").fill("tn 09 ab 1234");
    await page.getByTestId("dc-action-submit").click();
    await expect(page.getByText(/dispatched\./)).toBeVisible();

    await page.getByRole("radio", { name: "In transit" }).click();
    await expect(page.getByText("TN 09 AB 1234")).toBeVisible();
    await page.getByTestId("dc-lr").first().click();
    await page.getByTestId("dc-lr-no").fill("LR-100");
    await page.getByTestId("dc-action-submit").click();
    await expect(page.getByText("LR-100").first()).toBeVisible();
    await page.getByTestId("dc-deliver").first().click();
    await page.getByTestId("dc-received-by").fill("Ravi");
    await page.getByTestId("dc-action-submit").click();
    await expect(page.getByText(/marked delivered\./)).toBeVisible();
    await page.getByRole("radio", { name: "Delivered" }).click();
    await page.getByTestId("dc-open").first().click();
    await expect(page.getByTestId("dc-drawer")).toContainText("Received by");
    await expect(page.getByTestId("dc-print")).toBeVisible();
  });

  test("one invoice bills two sent challans of an order exactly, and only once", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.pharmacists", "sample"));
    await confirmedOrder(page);
    await pack(page, "6");
    await pack(page, "4");
    await page.goto("/wholesale/dispatch/");
    for (const left of [1, 0]) {
      await page.getByTestId("dc-dispatch").first().click();
      await page.getByTestId("dc-action-submit").click();
      await expect(page.getByTestId("dc-dispatch")).toHaveCount(left);
    }
    await page.goto("/sales/challans/");
    await page.getByTestId("dc-open").first().click();
    await page.getByTestId("dc-drawer-invoice").click();
    const line = page.getByTestId("dci-line");
    await expect(line).toContainText("4 sent");
    await page.getByTestId("dci-other").click();
    await expect(line).toContainText("10 sent");
    await page.getByTestId("dci-submit").click();
    await expect(page.getByTestId("dci-error")).toContainText("Choose the pharmacist");
    await page.getByTestId("dci-pharmacist").click();
    await page.getByRole("option").first().click();
    // Moving part to another batch must still add up to what was sent.
    await page.getByTestId("dci-qty").first().fill("7");
    await page.getByTestId("dci-submit").click();
    await expect(page.getByTestId("dci-error")).toContainText("must add up to exactly that");
    await page.getByTestId("dci-qty").nth(1).fill("3");
    await page.getByTestId("dci-submit").click();
    await expect(page.getByText(/made from 2 challans\./)).toBeVisible();
    await expect(page.getByText(/INV\/26-27\//).first()).toBeVisible();
    await page.getByTestId("dc-open").first().click();
    await expect(page.getByTestId("dc-drawer")).toContainText("INV/26-27/");
    await expect(page.getByTestId("dc-drawer-invoice")).toHaveCount(0);
  });

  test("goods that aren't in stock can't be invoiced yet", async ({ page }) => {
    await signUpThroughForm(page);
    await confirmedOrder(page);
    await pack(page, "6");
    await page.goto("/wholesale/dispatch/");
    await page.getByTestId("dc-dispatch").first().click();
    await page.getByTestId("dc-action-submit").click();
    await expect(page.getByText(/dispatched\./)).toBeVisible();
    await setFlag(page, "short");
    await page.goto("/sales/challans/");
    await page.getByTestId("dc-open").first().click();
    await page.getByTestId("dc-drawer-invoice").click();
    await expect(page.getByTestId("dci-blocked")).toBeVisible();
    await expect(page.getByTestId("dci-line")).toContainText("2 not in stock");
    await expect(page.getByTestId("dci-submit")).toBeDisabled();
  });

  test("sets the cases of a packed challan, prints a slip per case and reads the POD register", async ({ page }) => {
    await signUpThroughForm(page);
    await confirmedOrder(page);
    await pack(page, "6");
    await page.goto("/wholesale/dispatch/");
    await page.getByTestId("dc-open").first().click();
    await expect(page.getByTestId("dc-cases-empty")).toBeVisible();
    await page.getByTestId("dc-edit-cases").click();
    await page.getByTestId("case-weight").fill("4.5");
    await page.getByTestId("case-line").first().click();
    await page.getByRole("option").first().click();
    await page.getByTestId("case-qty").first().fill("9");
    await page.getByTestId("cases-save").click();
    await expect(page.getByTestId("cases-error")).toContainText("only 6.000 left");
    await page.getByTestId("case-qty").first().fill("4");
    await page.getByTestId("cases-save").click();
    await expect(page.getByTestId("dc-case").first()).toContainText("Case 1");
    await expect(page.getByTestId("dc-unassigned")).toContainText("2.000");
    await expect(page.getByTestId("dc-print-slips")).toBeVisible();
    await expect(page.getByRole("heading", { name: /^Cases of / })).toHaveCount(0);
    await page.keyboard.press("Escape");
    await page.getByRole("button", { name: "Acknowledgements (POD)" }).or(page.getByRole("radio", { name: "Acknowledgements (POD)" })).click();
    await expect(page.getByTestId("pod-report")).toBeVisible();
    await expect(page.getByText("Every dispatched challan is acknowledged.")).toBeVisible();
  });

  test("cancelling a packed challan needs a reason and gives the quantity back", async ({ page }) => {
    await signUpThroughForm(page);
    await confirmedOrder(page);
    await pack(page, "10");
    await page.getByTestId("dc-cancel").first().click();
    await page.getByTestId("dc-action-submit").click();
    await expect(page.getByText("Say why you are cancelling this challan.")).toBeVisible();
    await page.getByTestId("dc-cancel-reason").fill("Customer postponed");
    await page.getByTestId("dc-action-submit").click();
    await expect(page.getByText(/^Challan .+ cancelled\.$/)).toBeVisible();
    await page.goto("/sales/challans/new/");
    await page.getByRole("combobox", { name: /Sales order/ }).click();
    await page.getByRole("option").first().click();
    await page.getByTestId("dc-start").click();
    await expect(page.getByTestId("dc-qty-0")).toHaveValue("10");
  });

  test("a stale answer, missing numbering and a failed load are explained", async ({ page }) => {
    await signUpThroughForm(page);
    await confirmedOrder(page);
    await setFlag(page, "noseries");
    await page.goto("/sales/challans/new/");
    await page.getByRole("combobox", { name: /Sales order/ }).click();
    await page.getByRole("option").first().click();
    await page.getByTestId("dc-start").click();
    await expect(page.getByTestId("dc-lines")).toBeVisible();
    await page.getByRole("button", { name: "Save challan" }).click();
    await expect(page.getByTestId("dc-series-error")).toContainText("Delivery challan series");
    await setFlag(page, null);
    await pack(page, "3");
    await setFlag(page, "conflict");
    await page.getByTestId("dc-dispatch").first().click();
    await page.getByTestId("dc-action-submit").click();
    await expect(page.getByRole("button", { name: "Close and reload the list" })).toBeVisible();
    await page.getByRole("button", { name: "Close and reload the list" }).click();
    await setFlag(page, "error");
    await page.goto("/sales/challans/");
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible();
  });
});
