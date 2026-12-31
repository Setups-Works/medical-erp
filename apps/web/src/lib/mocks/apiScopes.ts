/** The scopes seeded by V202612302600, and V202612302800, for the mocks (ADM-12). */
export const API_SCOPES = [
  {
    "code": "items.read",
    "label": "Read medicines",
    "description": "Names, packs, barcodes, manufacturers and tax rates.",
    "permissions": [
      "catalog.item.view"
    ],
    "writes": false,
    "personalData": false,
    "endpoints": [
      {
        "method": "GET",
        "path": "/api/v1/items",
        "summary": "List medicines, one page at a time"
      },
      {
        "method": "GET",
        "path": "/api/v1/items/search",
        "summary": "Search medicines by name, salt or barcode"
      },
      {
        "method": "GET",
        "path": "/api/v1/items/*",
        "summary": "One medicine"
      },
      {
        "method": "GET",
        "path": "/api/v1/items/*/barcodes",
        "summary": "Barcodes of a medicine"
      }
    ]
  },
  {
    "code": "items.write",
    "label": "Add and change medicines",
    "description": "Create and edit medicines and barcodes, one by one or in bulk. Bulk changes wait for approval in Marunthagam.",
    "permissions": [
      "catalog.item.view",
      "catalog.item.manage",
      "catalog.bulk.update"
    ],
    "writes": true,
    "personalData": false,
    "endpoints": [
      {
        "method": "GET",
        "path": "/api/v1/items/add-options",
        "summary": "Choices for the fields of a new medicine"
      },
      {
        "method": "POST",
        "path": "/api/v1/items",
        "summary": "Add a medicine"
      },
      {
        "method": "GET",
        "path": "/api/v1/items/*",
        "summary": "One medicine, with the version needed to change it"
      },
      {
        "method": "PUT",
        "path": "/api/v1/items/*",
        "summary": "Change a medicine"
      },
      {
        "method": "POST",
        "path": "/api/v1/items/*/barcodes",
        "summary": "Add a barcode"
      },
      {
        "method": "POST",
        "path": "/api/v1/bulk-updates/preview",
        "summary": "See what a bulk change would touch"
      },
      {
        "method": "POST",
        "path": "/api/v1/bulk-updates",
        "summary": "Ask for a bulk change; someone approves it in Marunthagam"
      },
      {
        "method": "GET",
        "path": "/api/v1/bulk-updates/*",
        "summary": "Status of a bulk change"
      }
    ]
  },
  {
    "code": "prices.read",
    "label": "Read price lists",
    "description": "Price lists and the prices in them.",
    "permissions": [
      "pricing.pricelist.view"
    ],
    "writes": false,
    "personalData": false,
    "endpoints": [
      {
        "method": "GET",
        "path": "/api/v1/price-lists",
        "summary": "List price lists"
      },
      {
        "method": "GET",
        "path": "/api/v1/price-lists/*/items",
        "summary": "Prices in a list"
      }
    ]
  },
  {
    "code": "stock.read",
    "label": "Read stock",
    "description": "Stock on hand by medicine and batch, with expiry.",
    "permissions": [
      "inventory.stock.view"
    ],
    "writes": false,
    "personalData": false,
    "endpoints": [
      {
        "method": "GET",
        "path": "/api/v1/stock",
        "summary": "Stock on hand by medicine"
      },
      {
        "method": "GET",
        "path": "/api/v1/stock/batches",
        "summary": "Stock on hand by batch"
      },
      {
        "method": "GET",
        "path": "/api/v1/stock/items/*/batches",
        "summary": "Batches of one medicine"
      },
      {
        "method": "GET",
        "path": "/api/v1/stock/branches",
        "summary": "Branches with stock"
      }
    ]
  },
  {
    "code": "customers.read",
    "label": "Read customers",
    "description": "Names, phone numbers, addresses and GST numbers.",
    "permissions": [
      "party.customer.view"
    ],
    "writes": false,
    "personalData": true,
    "endpoints": [
      {
        "method": "GET",
        "path": "/api/v1/customers",
        "summary": "List customers, one page at a time"
      },
      {
        "method": "GET",
        "path": "/api/v1/customers/*",
        "summary": "One customer"
      }
    ]
  },
  {
    "code": "customers.write",
    "label": "Add and change customers",
    "description": "Create customers and change their contact details.",
    "permissions": [
      "party.customer.view",
      "party.customer.create"
    ],
    "writes": true,
    "personalData": true,
    "endpoints": [
      {
        "method": "POST",
        "path": "/api/v1/customers",
        "summary": "Add a customer"
      },
      {
        "method": "GET",
        "path": "/api/v1/customers/*",
        "summary": "One customer, with the version needed to change it"
      },
      {
        "method": "PUT",
        "path": "/api/v1/customers/*/contact",
        "summary": "Change contact details"
      }
    ]
  },
  {
    "code": "suppliers.read",
    "label": "Read suppliers",
    "description": "Names, contacts and GST numbers.",
    "permissions": [
      "party.supplier.view"
    ],
    "writes": false,
    "personalData": true,
    "endpoints": [
      {
        "method": "GET",
        "path": "/api/v1/suppliers",
        "summary": "List suppliers, one page at a time"
      },
      {
        "method": "GET",
        "path": "/api/v1/suppliers/*",
        "summary": "One supplier"
      }
    ]
  },
  {
    "code": "orders.read",
    "label": "Read sales orders",
    "description": "Orders, their lines and their status.",
    "permissions": [
      "sales.order.view"
    ],
    "writes": false,
    "personalData": true,
    "endpoints": [
      {
        "method": "GET",
        "path": "/api/v1/sales-orders",
        "summary": "List sales orders"
      },
      {
        "method": "GET",
        "path": "/api/v1/sales-orders/*",
        "summary": "One sales order"
      }
    ]
  },
  {
    "code": "orders.write",
    "label": "Place sales orders",
    "description": "Create, confirm and cancel sales orders. Bills are still made in Marunthagam.",
    "permissions": [
      "sales.order.view",
      "sales.order.manage"
    ],
    "writes": true,
    "personalData": true,
    "endpoints": [
      {
        "method": "GET",
        "path": "/api/v1/sales-orders/options",
        "summary": "Choices for the fields of a new order"
      },
      {
        "method": "POST",
        "path": "/api/v1/sales-orders",
        "summary": "Place an order (send an Idempotency-Key)"
      },
      {
        "method": "GET",
        "path": "/api/v1/sales-orders/*",
        "summary": "One sales order"
      },
      {
        "method": "POST",
        "path": "/api/v1/sales-orders/*/confirm",
        "summary": "Confirm an order"
      },
      {
        "method": "POST",
        "path": "/api/v1/sales-orders/*/cancel",
        "summary": "Cancel an order"
      }
    ]
  },
  {
    "code": "invoices.read",
    "label": "Read sales bills",
    "description": "Bills and credit notes with their lines and tax. A bill can show what a person buys.",
    "permissions": [
      "sales.invoice.view",
      "returns.creditnote.view"
    ],
    "writes": false,
    "personalData": true,
    "endpoints": [
      {
        "method": "GET",
        "path": "/api/v1/sales/invoices",
        "summary": "List sales bills"
      },
      {
        "method": "GET",
        "path": "/api/v1/sales/invoices/*",
        "summary": "One sales bill"
      },
      {
        "method": "GET",
        "path": "/api/v1/sales-credit-notes",
        "summary": "List credit notes"
      },
      {
        "method": "GET",
        "path": "/api/v1/sales-credit-notes/*",
        "summary": "One credit note"
      }
    ]
  },
  {
    "code": "purchases.read",
    "label": "Read purchase bills",
    "description": "Purchase bills with their lines and tax.",
    "permissions": [
      "purchase.invoice.view"
    ],
    "writes": false,
    "personalData": false,
    "endpoints": [
      {
        "method": "GET",
        "path": "/api/v1/purchase-invoices",
        "summary": "List purchase bills"
      },
      {
        "method": "GET",
        "path": "/api/v1/purchase-invoices/*",
        "summary": "One purchase bill"
      }
    ]
  },
  {
    "code": "payments.read",
    "label": "Read customer payments",
    "description": "Receipts and the bills they pay.",
    "permissions": ["payment.customer.view"],
    "writes": false,
    "personalData": true,
    "endpoints": [
      { "method": "GET", "path": "/api/v1/customer-receipts", "summary": "List customer receipts" },
      { "method": "GET", "path": "/api/v1/customer-receipts/*", "summary": "One receipt" }
    ]
  }
];
