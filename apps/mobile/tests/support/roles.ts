/**
 * What the standard roles may do, as the migrations give it to a new business (read from a migrated database on 02-01-2027), cut down to
 * the permissions the app looks at. Tests only: the app never knows a role. A business can change its roles.
 */
export const standardRoles = {
  owner: ["approval.request.decide", "approval.request.view", "catalog.item.view", "fieldsales.visit.manage", "inventory.adjustment.view", "inventory.count.manage", "inventory.count.view", "inventory.lowstock.view", "inventory.stock.view", "party.customer.view", "party.outstanding.view", "party.supplier.view", "payment.collection.record", "payment.customer.manage", "payment.customer.view", "payment.supplier.view", "purchase.invoice.create", "purchase.order.manage", "purchase.order.view", "reporting.dashboard.view", "reporting.gst.view", "reporting.profit.view", "reporting.purchase.view", "reporting.sales.view", "reporting.salesman.view", "returns.sales.manage", "returns.sales.view", "sales.bill.create", "sales.challan.manage", "sales.challan.view", "sales.dashboard.view", "sales.held.view", "sales.invoice.dispatch", "sales.invoice.view", "sales.order.manage", "sales.order.view", "sales.target.view", "sales.wholesale.view", "tenancy.branch.view", "trade.connection.manage"],
  branchManager: ["approval.request.decide", "approval.request.view", "catalog.item.view", "fieldsales.visit.manage", "inventory.adjustment.view", "inventory.count.manage", "inventory.count.view", "inventory.lowstock.view", "inventory.stock.view", "party.customer.view", "party.supplier.view", "purchase.invoice.create", "purchase.order.manage", "purchase.order.view", "reporting.dashboard.view", "reporting.purchase.view", "reporting.sales.view", "reporting.salesman.view", "returns.sales.manage", "returns.sales.view", "sales.bill.create", "sales.challan.manage", "sales.challan.view", "sales.dashboard.view", "sales.held.view", "sales.invoice.dispatch", "sales.invoice.view", "sales.order.manage", "sales.order.view", "sales.target.view", "tenancy.branch.view", "trade.connection.manage"],
  pharmacist: ["approval.request.view", "catalog.item.view", "inventory.count.manage", "inventory.count.view", "inventory.lowstock.view", "inventory.stock.view", "party.customer.view", "returns.sales.manage", "sales.bill.create", "sales.dashboard.view", "sales.held.view", "sales.invoice.view"],
  billingOperator: ["approval.request.view", "catalog.item.view", "party.customer.view", "returns.sales.manage", "sales.bill.create", "sales.dashboard.view", "sales.held.view", "sales.invoice.view"],
  inventoryManager: ["approval.request.view", "catalog.item.view", "inventory.count.manage", "inventory.count.view", "inventory.lowstock.view", "inventory.stock.view", "party.supplier.view", "purchase.invoice.create", "purchase.order.manage", "reporting.purchase.view", "reporting.sales.view", "sales.invoice.dispatch"],
  accountant: ["approval.request.view", "party.customer.view", "party.supplier.view", "payment.collection.record", "payment.customer.view", "payment.supplier.view", "reporting.gst.view", "reporting.profit.view", "reporting.purchase.view", "sales.invoice.view"],
  cashier: [],
  auditor: [],
  salesRep: ["fieldsales.visit.manage", "payment.collection.record"],
};

/** People a business adds itself: there is no standard role for them. Permissions as in docs/mobile/screens.json. */
export const customRoles = {
  distributorManager: ["sales.order.view", "sales.order.manage", "sales.invoice.view", "sales.invoice.dispatch", "sales.challan.manage", "party.customer.view", "catalog.item.view", "inventory.stock.view", "reporting.sales.view", "sales.challan.view", "sales.wholesale.view"],
  deliveryPerson: ["sales.challan.manage", "sales.challan.view"],
  /** The owner of a business that is still being set up, with what the set-up asks for. */
  newOwner: [...standardRoles.owner, "tenancy.onboarding.view", "tenancy.onboarding.manage", "tenancy.numbering.manage", "catalog.item.manage", "imports.job.manage"],
};
