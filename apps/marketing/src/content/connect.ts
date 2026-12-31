/*
 * Moving in from other software, and the API. Facts: docs/planning/CURRENT_STATE.md (PLT-26, INT-05, INT-16), the app's imports and developer
 * modules. The heading names are the app's own reading of these exports (import_source_alias) and are NOT confirmed by the makers: the copy calls
 * them examples and the feature is switched on with the pharmacy. Native files of those programs can't be read.
 */
export type Source = { name: string; cols: [theirs: string, ours: string, sample: string][] };
export const sources: Source[] = [
  { name: "Marg ERP", cols: [["Item Name", "Name", "Zerinova 10"], ["Salt", "Salt", "Cetirizine 10 mg"], ["Company", "Maker", "Kurinji Healthcare"], ["Packing", "Pack", "Strip of 10"]] },
  { name: "TallyPrime", cols: [["Stock Item Name", "Name", "Zerinova 10"], ["HSN/SAC", "HSN code", "3004"]] },
  { name: "BUSY", cols: [["Item Name", "Name", "Zerinova 10"], ["Print Name", "Name on the bill", "Zerinova"], ["Alias", "Code", "ZER10"], ["HSN Code", "HSN code", "3004"]] },
  { name: "Vyapar", cols: [["Item name", "Name", "Zerinova 10"], ["Item code", "Code", "ZER10"], ["Brand", "Brand", "Zerinova"], ["HSN", "HSN code", "3004"]] },
  { name: "GoFrugal", cols: [["Item Name", "Name", "Zerinova 10"], ["Item Code", "Code", "ZER10"], ["Brand", "Brand", "Zerinova"], ["HSN Code", "HSN code", "3004"]] },
  { name: "Excel or paper", cols: [["Name", "Name", "Zerinova 10"], ["Salt", "Salt", "Cetirizine 10 mg"], ["Manufacturer", "Maker", "Kurinji Healthcare"], ["Pack", "Pack", "Strip of 10"]] },
];

/** Rows of the sample file. `problem` keeps a row out until it is fixed. */
export const fileRows: { name: string; pack: string; problem?: string }[] = [
  { name: "Zerinova 10", pack: "Strip of 10" },
  { name: "Pantoveda 40", pack: "Strip of 15" },
  { name: "Telmivora 40", pack: "Strip of 15", problem: "Maker not found: Mulai Pharma" },
  { name: "Panrelief 650", pack: "Strip of 10" },
  { name: "Zerinova 10", pack: "Strip of 10", problem: "The same medicine is on row 1" },
];
export const fileTotal = { rows: 1240, good: 1238 };

export type Call = { id: string; label: string; scope: string; method: "GET" | "POST"; path: string; body?: string; answer: string };
export const calls: Call[] = [
  { id: "items", label: "Find a medicine", scope: "items.read", method: "GET", path: "/api/v1/items/search?q=zer",
    answer: `{\n  "items": [\n    {\n      "code": "ZER10",\n      "name": "Zerinova 10",\n      "genericName": "Cetirizine 10 mg",\n      "packLabel": "Strip of 10",\n      "rxRequired": false\n    }\n  ]\n}` },
  { id: "stock", label: "Check its batches", scope: "stock.read", method: "GET", path: "/api/v1/stock/items/{id}/batches",
    answer: `{\n  "batches": [\n    {\n      "batchNo": "CT118",\n      "expiryDate": "2028-03-31",\n      "branchName": "Main Road",\n      "qty": "42.0000",\n      "mrp": "38.0000"\n    }\n  ]\n}` },
  { id: "order", label: "Place an order", scope: "orders.write", method: "POST", path: "/api/v1/sales-orders", body: `{\n  "customerId": "0193…",\n  "source": "OTHER",\n  "lines": [\n    {\n      "itemId": "0193…",\n      "qty": "20",\n      "rate": "34.00"\n    }\n  ]\n}`,
    answer: `{\n  "docNo": "SO/26-27/000084",\n  "status": "DRAFT",\n  "lines": [\n    {\n      "itemName": "Zerinova 10",\n      "qty": "20.0000"\n    }\n  ]\n}` },
  { id: "bill", label: "Read a bill", scope: "invoices.read", method: "GET", path: "/api/v1/sales/invoices/{id}",
    answer: `{\n  "docNo": "INV/26-27/000417",\n  "docDate": "2026-12-24",\n  "paymentMode": "UPI",\n  "totals": {\n    "taxable": "180.9500",\n    "tax": "9.0500",\n    "net": "190.0000"\n  }\n}` },
];

export const events = [
  { code: "bill.posted", label: "A bill was saved", path: "/api/v1/sales/invoices/{id}" },
  { code: "order.confirmed", label: "An order was confirmed", path: "/api/v1/sales-orders/{id}" },
  { code: "purchase.posted", label: "Goods came in", path: "/api/v1/purchase-invoices/{id}" },
  { code: "payment.received", label: "A customer paid", path: "/api/v1/customer-receipts/{id}" },
];
/** Waits between tries (backend DeveloperProperties.Webhook.retryAfter): about 21 hours in all. */
export const waits = ["At once", "1 min later", "5 min later", "30 min later", "2 hours later", "6 hours later", "12 hours later"];
