import type { QaCase } from "./qa-cases";

/**
 * End-to-end checks of the whole software, written by hand. Amounts come from docs/product/HOW_A_PHARMACY_WORKS.md and
 * contracts/test-vectors, so a tester compares with exact numbers. Keep ids stable: results are stored against them.
 */
type Flow = { id: string; group: string; name: string; about: string; pages: string[]; cases: QaCase[] };
const c = (id: string, title: string, steps: string[], expected: string[], type = "Flow"): QaCase => ({ id, title, type, steps, expected });

export const FLOWS: Flow[] = [
  {
    id: "new-business", group: "1. Set-up", name: "A new business signs up and is ready to bill", about: "From the sign-up page to an empty but working shop.", pages: ["/signup", "/onboarding", "/dashboard"],
    cases: [
      c("signup", "Sign up", ["Open /signup in a private window.", "Enter your name, mobile 9000000001, a new .example email, a password, a business name and the state Tamil Nadu.", "Press “Continue”, then “Create account”."], ["The account is created and you are signed in.", "Using the same email again is refused with a clear message."]),
      c("setup", "Finish the set-up steps", ["Open /onboarding.", "Complete every step. Leave halfway once, sign out, and come back."], ["Progress is kept when you come back.", "The checklist shows each finished step as done."]),
      c("empty", "An empty shop looks right", ["Open /dashboard, /masters/items, /inventory/stock and /sales/invoices."], ["Each shows zero or a helpful empty message. No errors and no other business’s data."]),
    ],
  },
  {
    id: "staff", group: "1. Set-up", name: "Invite staff and limit what they can do", about: "Roles decide what each person sees.", pages: ["/admin/users", "/invite", "/admin/roles"],
    cases: [
      c("invite", "Invite a billing operator", ["As owner, open /admin/users and press “Invite person”.", "Enter a name and email, choose the role Billing Operator, and send.", "Open the invitation link in a private window and set a password."], ["The person can sign in and lands on POS billing.", "The link cannot be used a second time."]),
      c("limits", "The operator sees only their work", ["As the operator, check the menu.", "Type /finance/profit-and-loss and /admin/users in the address bar."], ["Finance and administration are not in the menu, and both addresses are refused."]),
      c("remove", "Remove access", ["As owner, deactivate the operator.", "In the operator’s window, click any menu item."], ["The operator is signed out or refused, and cannot sign in again."]),
    ],
  },
  {
    id: "purchase-to-stock", group: "2. Buying and stock", name: "Buy medicine and see the stock go up", about: "Medicine → supplier → purchase invoice → batch stock → supplier balance.", pages: ["/masters/items/new", "/masters/suppliers/new", "/purchase/invoices/new", "/inventory/batches"],
    cases: [
      c("masters", "Add a medicine and a supplier", ["Add a medicine “QA Paracetamol 500”, HSN 30049099, GST 5 %, 15 tablets in a pack.", "Add a supplier “QA Distributors” in your own state."], ["Both are saved and can be found by search."]),
      c("invoice", "Enter the purchase", ["Open /purchase/invoices/new and choose the supplier.", "Add the medicine: batch QA1, expiry next year, quantity 10, free 1, rate (PTR) 24.00, MRP 33.60.", "Enter a supplier invoice number and date, check the totals, and press “Post into stock”."], ["Before GST ₹240.00, GST ₹12.00, total ₹252.00.", "The purchase is posted and can no longer be edited."]),
      c("stock", "Check the stock and the supplier", ["Open /inventory/batches and find batch QA1.", "Open the supplier’s ledger."], ["Stock went up by 11 (10 bought + 1 free).", "The business owes the supplier ₹252.00."]),
      c("duplicate", "The same supplier bill twice", ["Enter another purchase with the same supplier and the same supplier invoice number."], ["It is refused as a duplicate."], "Safety"),
    ],
  },
  {
    id: "transfer", group: "2. Buying and stock", name: "Move stock between branches", about: "Stock leaves one branch, travels, and arrives at the other.", pages: ["/inventory/transfers", "/inventory/stock"],
    cases: [
      c("send", "Send", ["Note the stock of one batch in branch A and branch B.", "Press “New transfer”, add 2 of that batch from A to B, and press “Send the stock”."], ["A goes down by 2. B has not changed. The transfer shows as on the way."]),
      c("receive", "Receive", ["Switch to branch B and press “Receive” on the transfer."], ["B goes up by 2. The total of both branches is the same as at the start."]),
      c("too-much", "Send more than you have", ["Try to send more than branch A holds."], ["It is refused and no stock moves."], "Safety"),
    ],
  },
  {
    id: "count", group: "2. Buying and stock", name: "Count the stock and correct it", about: "A physical count changes stock only through a recorded difference.", pages: ["/inventory/audit", "/inventory/movements"],
    cases: [
      c("count", "Count with a difference", ["Open /inventory/audit, press “Start a count” and choose a few medicines.", "Enter 1 less than the system shows for one batch, and the exact number for the rest.", "Press “Save counts”, then “Post the differences”."], ["Only the one batch changes, by −1, with a reason."]),
      c("trace", "Trace it", ["Open /inventory/movements and filter by that medicine."], ["The correction is listed with who, when and why. All movements add up to the stock now."]),
    ],
  },
  {
    id: "supplier-return", group: "2. Buying and stock", name: "Return stock to the supplier", about: "Stock goes down and the supplier owes less.", pages: ["/purchase/returns/new", "/purchase/debit-notes"],
    cases: [
      c("return", "Return 1 strip", ["Open /purchase/returns/new and choose QA Distributors.", "Return 1 of batch QA1 at 24.00 and give a reason."], ["Stock goes down by 1. A debit note of ₹25.20 (₹24.00 + 5 % GST) is made.", "The supplier’s balance goes down by the same amount."]),
      c("limit", "Return more than bought", ["Try to return more than is in stock."], ["It is refused."], "Safety"),
    ],
  },
  {
    id: "counter-sale", group: "3. Counter billing", name: "Bill a walk-in customer", about: "The most used screen: search, batch, discount, payment, print.", pages: ["/sales/pos", "/sales/invoices"],
    cases: [
      c("bill", "A cash bill with a discount", ["Open /sales/pos. Press F2 and type “QA Para”. Press Enter.", "Quantity 2, discount 10 %.", "Press F10, take cash 100, and save."], ["2 × ₹33.60 less 10 % is ₹60.48. Taxable ₹57.60, CGST ₹1.44, SGST ₹1.44.", "The bill is ₹60.00 after a round-off of −₹0.48, and change is ₹40.00.", "Stock of the batch goes down by 2."]),
      c("loose", "Sell loose tablets", ["Bill 5 loose tablets of the same medicine (15 in a strip), no discount."], ["The line is ₹11.20 (₹2.24 each).", "Stock goes down by 5 tablets, one third of a strip."]),
      c("keyboard", "A whole bill without the mouse", ["Make another bill using only the keyboard: F2 to search, Enter, F10 to save."], ["You never need the mouse, and the screen is ready for the next bill."], "Look"),
      c("hold", "Hold and recall", ["Add 2 medicines and press F6 to hold.", "Bill another customer, then press F7 and recall the first."], ["The held bill comes back exactly as it was. Stock did not move while it was held."]),
      c("posted", "A saved bill cannot be changed", ["Open the bill from /sales/invoices and look for a way to edit it."], ["There is none. It can only be cancelled or returned."], "Safety"),
    ],
  },
  {
    id: "billing-safety", group: "3. Counter billing", name: "Sales that must be stopped", about: "Patient safety and legal rules at the counter.", pages: ["/sales/pos", "/compliance/registers/h1"],
    cases: [
      c("expired", "Expired stock", ["Use a medicine that has an expired batch and a good one.", "Add it on the POS, and try to choose the expired batch."], ["The batch that expires first among the good ones is picked.", "The expired batch cannot be sold."], "Safety"),
      c("h1", "Schedule H1 needs a prescription", ["Add a medicine marked Schedule H1 and press F10.", "Then press F4, enter the doctor and patient (made-up names), and save."], ["The first try is stopped and asks for the prescription.", "After saving, /compliance/registers/h1 has a new line with the doctor, patient, medicine and quantity."], "Safety"),
      c("mrp", "Above the MRP", ["Try to set a price above the printed MRP."], ["It is refused."], "Safety"),
      c("oversell", "More than the stock", ["Try to bill more than is in stock.", "Then, with exactly 1 left, save a bill for it on two computers at the same moment."], ["The first is refused. In the second test only one bill is saved. Stock never goes below zero."], "Safety"),
      c("discount", "Discount above the limit", ["As a Billing Operator, give a discount above your limit."], ["It asks for a manager’s approval. After approval the bill is saved with that discount."], "Safety"),
    ],
  },
  {
    id: "sales-return", group: "3. Counter billing", name: "A customer returns medicine", about: "Money back at the same price, and stock only if it can be sold again.", pages: ["/sales/returns/new", "/sales/credit-notes"],
    cases: [
      c("return", "Return 1 of the 2 strips", ["Open /sales/returns/new and choose the ₹60.00 bill.", "Return 1 strip, give a reason, and finish it."], ["The refund uses the billed price and GST, about ₹30.24 before round-off.", "A credit note is made and linked to the bill."]),
      c("stock", "Good and damaged goods", ["Make one return as good and one as damaged."], ["Only the good one goes back to stock that can be sold."]),
      c("twice", "Return more than was sold", ["Try to return 2 more strips from the same bill."], ["It is refused. Only 1 strip is left to return."], "Safety"),
    ],
  },
  {
    id: "day-end", group: "3. Counter billing", name: "Open and close the counter", about: "Cash in the drawer must match the bills.", pages: ["/sales/counter-closing", "/sales/cash-register"],
    cases: [
      c("close", "Close with the right cash", ["Press “Open the shift” with opening cash 500.", "Make a cash bill of ₹60.00 and a UPI bill.", "Press “Count the cash and close”, count ₹560, and close."], ["Expected cash is ₹560.00 and the difference is ₹0.00. UPI is shown separately."]),
      c("short", "Close with cash missing", ["Repeat, but count ₹10 less."], ["A shortage of ₹10.00 is shown and recorded with your note."]),
    ],
  },
  {
    id: "credit", group: "4. Wholesale and credit", name: "Sell on credit and collect the money", about: "Limit, due bills, and a receipt spread over the oldest bills.", pages: ["/wholesale/credit", "/finance/receipts", "/finance/ledgers/customers"],
    cases: [
      c("limit", "Stop above the limit", ["Set a credit limit of ₹1,000 for a customer.", "Bill ₹500 and ₹300 on credit. Then try another bill of ₹500 on credit."], ["The first two are saved and the customer owes ₹800.00.", "The third is stopped because it goes above ₹1,000."]),
      c("receipt", "Receive part of it", ["Record a receipt of ₹650 from the customer."], ["The ₹500 bill is fully paid and ₹150 goes to the ₹300 bill.", "The customer now owes ₹150.00, and the ledger shows the same."]),
    ],
  },
  {
    id: "wholesale-order", group: "4. Wholesale and credit", name: "Order, invoice, dispatch and deliver", about: "A retailer’s order becomes a tax invoice and reaches the shop.", pages: ["/wholesale/retailer-orders", "/wholesale/orders/processing", "/wholesale/dispatch", "/wholesale/delivery"],
    cases: [
      c("order", "Confirm the order", ["Create an order for a retailer with 2 medicines.", "Open it in /wholesale/retailer-orders and press “Confirm”."], ["The order is confirmed. It is not a tax document and no stock leaves yet."]),
      c("invoice", "Pick and invoice", ["Open /wholesale/orders/processing, print the pick list, and press “Invoice what is ready”."], ["The invoice has the order’s rates, schemes and free goods. Stock goes down, free goods included.", "What was not ready stays as a backorder."]),
      c("deliver", "Dispatch and deliver", ["Dispatch it with a transporter and vehicle number, then mark it delivered."], ["The status changes at each step and shows who and when."]),
      c("igst", "A customer in another state", ["Invoice a customer whose GSTIN starts with another state’s code."], ["The invoice shows IGST only, no CGST or SGST. The total tax is the same."]),
    ],
  },
  {
    id: "books", group: "5. Money and tax", name: "The books agree with the bills", about: "Nobody types the accounts: every document posts them.", pages: ["/finance/day-book", "/finance/trial-balance", "/finance/profit-and-loss", "/finance/balance-sheet"],
    cases: [
      c("sale", "The ₹60.00 sale in the day book", ["Open /finance/day-book for the day and find the bill."], ["Cash is debited ₹60.00. Sales ₹57.60, CGST ₹1.44 and SGST ₹1.44 are credited, with round-off ₹0.48.", "Debits equal credits."]),
      c("balance", "Trial balance and balance sheet", ["Open the trial balance, then the balance sheet, for today."], ["Total debits equal total credits. Assets equal liabilities plus capital."]),
      c("pay", "Pay a supplier", ["Record a payment to QA Distributors for what is owed."], ["The supplier’s balance becomes ₹0.00, and cash or bank goes down by the same amount."]),
      c("lock", "A locked month stays closed", ["Lock last month in /finance/period-lock. Then try to save an expense dated last month."], ["It is refused and says the period is locked."], "Safety"),
    ],
  },
  {
    id: "gst-month", group: "5. Money and tax", name: "Prepare the GST month", about: "Sales, returns and purchases reach the GST pages.", pages: ["/gst/gstr-1", "/gst/gstr-3b", "/gst/hsn-summary", "/reports/gst"],
    cases: [
      c("match", "The same tax everywhere", ["For the test month, open GSTR-1, GSTR-3B, HSN summary and the tax report."], ["Output tax is the same on all four, with credit notes taken off.", "Input tax in GSTR-3B matches the purchases."]),
      c("export", "Export", ["Press “Download JSON” and “Download CSV” on GSTR-1 and open the files."], ["The files hold the same totals as the page.", "The page says it prepares the data. It never says the return was filed."]),
    ],
  },
  {
    id: "two-businesses", group: "6. Safety of the whole software", name: "Two businesses never see each other", about: "The most serious bug there could be. Report any leak as Critical.", pages: ["/masters/customers", "/sales/invoices", "/reports/sales"],
    cases: [
      c("lists", "Lists and search", ["Create a customer “QA Secret A” in business A.", "In business B, search for “Secret” in customers, global search, reports and exports."], ["Nothing from A appears anywhere in B."], "Access"),
      c("links", "Copied links", ["Copy the address of an invoice, a customer and a medicine from A. Open each while signed in to B."], ["Each says not found."], "Access"),
    ],
  },
  {
    id: "offline", group: "6. Safety of the whole software", name: "Bill without internet on the desktop app", about: "The counter never stops, and nothing is billed twice.", pages: ["desktop:/sync", "/sales/invoices"],
    cases: [
      c("offline", "Bill offline", ["Open the desktop app, sign in, then switch off the internet.", "Make 3 bills. Close and reopen the app."], ["All 3 are saved and printed. They are still there after reopening, marked as waiting to sync."]),
      c("sync", "Reconnect", ["Switch the internet on and open the sync page.", "Check /sales/invoices on the web."], ["Each bill appears once with the same total. Stock went down once."]),
    ],
  },
  {
    id: "trace", group: "6. Safety of the whole software", name: "Every change can be traced", about: "Who did what, and when.", pages: ["/admin/audit", "/admin/login-history"],
    cases: [
      c("audit", "Audit log", ["Change a medicine’s rack or name, and cancel a bill.", "Open /admin/audit."], ["Both are listed with your name, the time, and the old and new values.", "Nothing in the log can be edited or deleted."]),
      c("login", "Sign-in history", ["Sign in once with a wrong password, then the right one. Open /admin/login-history."], ["Both attempts are listed. No password is shown anywhere."]),
    ],
  },
];
