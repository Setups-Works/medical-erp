# Endpoint changes: move to the DTO, mapper and JPA request flow

Every endpoint moved to the flow below, and what a caller will notice. Update it in the same PR as the code.

```
JSON -> Request DTO -> Controller -> Service -> Mapper -> Entity -> Repository -> PostgreSQL
JSON <- Response DTO <- Controller <- Service <- Mapper <- Entity or projection
```

**Status:** all 82 catalog endpoints (30-12-2026), and all 55 party, 68 payment, 68 accounting, 28 pricing and 40 taxation endpoints (31-12-2026)
have moved, and so have all 64 compliance endpoints (31-12-2026). In returns, all
60 have moved (31-12-2026). In sales, all 182 have moved. In purchase, all 81
have moved (02-01-2027).

## Changes that apply to every moved endpoint

| What | Before | Now | Who notices |
|---|---|---|---|
| Where the permission is checked | In the service | On the controller (`@RequiresPermission`), before the body is read | A person without the permission who also sends an invalid body, or no `If-Match`, gets **403** `COMMON_PERMISSION_DENIED`; before it was 400 or 428 |

The permission itself does not change unless the table says so.

## catalog

### Brands (`/api/v1/brands`): moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/brands/options` | `catalog.item.manage` | same | none | same | none |
| `GET /api/v1/brands` | `catalog.item.manage` | same | same | same | none |
| `POST /api/v1/brands` | `catalog.item.manage` | same | same | same | none |
| `PUT /api/v1/brands/{id}` | `catalog.item.manage` | same | same | same | none |

The Java classes were renamed (`CreateBrandRequest`, `BrandResponse`, ...), but their OpenAPI schema names are kept, so
`packages/api-client` should not change.

### Manufacturers, storage conditions and units: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/manufacturers` | `catalog.item.manage` | same | same | same | none |
| `POST /api/v1/manufacturers` | `catalog.item.manage` | same | same | same | none |
| `PUT /api/v1/manufacturers/{id}` | `catalog.item.manage` | same | same | same | none |
| `GET /api/v1/storage-conditions` | `catalog.item.manage` | same | same | same | none |
| `POST /api/v1/storage-conditions` | `catalog.item.manage` | same | same | same | none |
| `PUT /api/v1/storage-conditions/{id}` | `catalog.item.manage` | same | same | same | none |
| `GET /api/v1/units` | `catalog.item.view` | same | same | same | none |
| `POST /api/v1/units` | `catalog.item.manage` | same | same | same | none |
| `PUT /api/v1/units/{id}` | `catalog.item.manage` | same | same | same | none |

### Categories, racks, unit conversions, salts and compositions: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/item-categories` | `catalog.item.manage` | same | same | same | none |
| `POST /api/v1/item-categories` | `catalog.item.manage` | same | same | same | none |
| `PUT /api/v1/item-categories/{id}` | `catalog.item.manage` | same | same | same | none |
| `GET /api/v1/racks` | `catalog.rack.view` | same | same | same | none |
| `POST /api/v1/racks` | `catalog.rack.manage` | same | same | same | none |
| `PUT /api/v1/racks/{id}` | `catalog.rack.manage` | same | same | same | none |
| `GET /api/v1/racks/{id}/items` | `catalog.rack.view` | same | same | same | none |
| `POST /api/v1/racks/{id}/items` | `catalog.rack.manage` | same | same | same | none |
| `DELETE /api/v1/racks/{id}/items/{itemId}` | `catalog.rack.manage` | same | none | none (204) | none |
| `GET /api/v1/racks/of-item/{itemId}` | `catalog.rack.view` | same | none | same | none |
| `GET /api/v1/unit-conversions` | `catalog.item.view` | same | none | same | none |
| `POST /api/v1/unit-conversions` | `catalog.item.manage` | same | same | same | none |
| `PUT /api/v1/unit-conversions/{id}` | `catalog.item.manage` | same | same | same | none |
| `DELETE /api/v1/unit-conversions/{id}` | `catalog.item.manage` | same | none | none (204) | none |
| `GET /api/v1/salts/options` | `catalog.item.view` | same | none | same | none |
| `GET /api/v1/salts` | `catalog.item.view` | same | same | same | none |
| `POST /api/v1/salts` | `catalog.item.manage` | same | same | same | none |
| `PUT /api/v1/salts/{id}` | `catalog.item.manage` | same | same | same | none |
| `GET /api/v1/compositions` | `catalog.item.view` | same | same | same | none |
| `POST /api/v1/compositions` | `catalog.item.manage` | same | same | same | none |
| `PUT /api/v1/compositions/{id}` | `catalog.item.manage` | same | same | same | none |

### Drug schedules, barcodes and bundles: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/drug-schedules` | `catalog.schedule.manage` | same | none | same | none |
| `PUT /api/v1/drug-schedules/{code}` | `catalog.schedule.manage` | same | same | same | none |
| `GET /api/v1/barcodes` | `catalog.item.view` | same | same | same | none |
| `GET /api/v1/barcodes/kinds` | **`catalog.item.view` (new)**; before, any signed-in person | same | none | same | none: the page's list already needs it |
| `GET /api/v1/barcodes/label-options` | `catalog.barcode.print` | same | none | same | none |
| `GET /api/v1/barcodes/lookup` | `catalog.item.view` | same | same | same | none |
| `GET /api/v1/items/{id}/barcodes` | `catalog.item.view` | same | none | same | none |
| `POST /api/v1/items/{id}/barcodes` | `catalog.item.manage` | same | same | same | none |
| `POST /api/v1/items/{id}/barcodes/generate` | `catalog.item.manage` | same | none | same | none |
| `DELETE /api/v1/items/{id}/barcodes/{barcodeId}` | `catalog.item.manage` | same | none | none (204) | none |
| `GET /api/v1/item-bundles/options` | `catalog.bundle.view` | same | none | same | none |
| `GET /api/v1/item-bundles` | `catalog.bundle.view` | same | same | same | none |
| `GET /api/v1/item-bundles/{id}` | `catalog.bundle.view` | same | none | same | none |
| `GET /api/v1/item-bundles/by-item/{itemId}` | `catalog.bundle.view` | same | none | same | none |
| `POST /api/v1/item-bundles` | `catalog.bundle.manage` | same | same | same | none |
| `PUT /api/v1/item-bundles/{id}` | `catalog.bundle.manage` | same | same | same | none |

### Medicines, bulk updates, cold chain and medicine reference: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/items/options` | `catalog.item.view` | same | same | same | none |
| `GET /api/v1/items` | `catalog.item.view` | same | same | same | none |
| `GET /api/v1/items/add-options` | `catalog.item.manage` | same | same | same | none |
| `POST /api/v1/items` | `catalog.item.manage` | same | same | same | none |
| `GET /api/v1/items/hsn-codes` | `catalog.item.manage` | same | same | same | none |
| `GET /api/v1/items/hsn-tax` | `catalog.item.manage` | same | same | same | none |
| `GET /api/v1/items/form-options` | `catalog.item.manage` | same | same | same | none |
| `GET /api/v1/items/{id}` | `catalog.item.view` | same | same | same | none |
| `PUT /api/v1/items/{id}` | `catalog.item.manage` | same | same | same | none |
| `GET /api/v1/items/{id}/profile` | `catalog.item.view` | same | same | same | none |
| `GET /api/v1/items/{id}/history` | `catalog.item.view` | same | same | same | none |
| `GET /api/v1/items/{id}/substitutes` | `catalog.item.view` | same | same | same | none |
| `GET /api/v1/items/{id}/drug-reference` | `catalog.item.view` | same | same | same | none |
| `POST /api/v1/items/merge` | `catalog.item.merge` | same | same | same | none |
| `GET /api/v1/items/export` | `catalog.item.export` | same | same | same | none |
| `GET /api/v1/items/discontinued` | `catalog.item.view` | same | same | same | none |
| `PUT /api/v1/items/{id}/discontinuation` | `catalog.item.discontinue` | same | same | same | none |
| `POST /api/v1/items/{id}/resume` | `catalog.item.discontinue` | same | same | same | none |
| `GET /api/v1/items/search` | `catalog.item.view` | same | same | same | none |
| `GET /api/v1/items/{itemId}/images` | `catalog.item.view` | same | same | same | none |
| `POST /api/v1/items/{itemId}/images` | `catalog.item.manage` | same | same | same | none |
| `GET /api/v1/items/{itemId}/images/{imageId}/content` | `catalog.item.view` | same | same | same | none |
| `DELETE /api/v1/items/{itemId}/images/{imageId}` | `catalog.item.manage` | same | same | same | none |
| `GET /api/v1/cold-chain-items` | `catalog.item.view` | same | same | same | none |
| `GET /api/v1/medicine-reference/search` | `catalog.item.manage` | same | same | same | none |
| `GET /api/v1/medicine-reference/products/{productId}` | `catalog.item.manage` | same | same | same | none |
| `POST /api/v1/bulk-updates/preview` | `catalog.bulk.update` | same | same | same | none |
| `POST /api/v1/bulk-updates` | `catalog.bulk.update` | same | same | same | none |
| `GET /api/v1/bulk-updates` | `catalog.bulk.update` | same | same | same | none |
| `GET /api/v1/bulk-updates/{id}` | `catalog.bulk.update` | same | same | same | none |
| `POST /api/v1/bulk-updates/{id}/approve` | `catalog.bulk.approve` | same | same | same | none |
| `POST /api/v1/bulk-updates/{id}/reject` | `catalog.bulk.approve` | same | same | same | none |

### Adding masters from a medicine

`POST /api/v1/items` and `PUT /api/v1/items/{id}` add the brand, pack unit, category, therapeutic class, salts and
composition a medicine names. If two people add the same new one at the same moment, the second save is now refused with 409
(`CATALOG_BRAND_NAME_TAKEN`, `CATALOG_UNIT_NAME_TAKEN`, `CATALOG_UNIT_CODE_TAKEN`, `CATALOG_CATEGORY_NAME_TAKEN`,
`CATALOG_SALT_NAME_TAKEN` or `CATALOG_COMPOSITION_EXISTS`) and works when repeated. Before, it carried on with the one the
other person had just added.

### Not moved yet

Nothing: all 82 catalog endpoints have moved.

## party

Where the table has several permissions, any one of them gets past the controller. On `/api/v1/parties/{id}` paths the
service then checks the one that fits the party (a supplier needs the supplier permission).

### Suppliers, customers, options and GSTIN look-up: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/suppliers` | `party.supplier.view` | same | same | same | none |
| `GET /api/v1/suppliers/{id}` | `party.supplier.view` | same | none | same | none |
| `POST /api/v1/suppliers` | `party.supplier.create` | same | same | same | none |
| `GET /api/v1/customers` | `party.customer.view` | same | same | same | none |
| `GET /api/v1/customers/{id}` | `party.customer.view` | same | none | same | none |
| `GET /api/v1/customers/{id}/sale-check` | `party.customer.view` or `sales.invoice.view` | same | none | same | none |
| `POST /api/v1/customers` | `party.customer.create` | same | same | same | none |
| `PUT /api/v1/customers/{id}/contact` | `party.customer.create` | same | same | same | none |
| `GET /api/v1/party-options` | `party.supplier.create` or `party.customer.create` or `party.supplier.view` or `party.customer.view` | same | none | same | none |
| `GET /api/v1/gstin-verifications/{gstin}` | `party.supplier.create` or `party.customer.create` or `tenancy.onboarding.manage` | same | none | same | none |

### Customer groups, terms, interest and transport: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/customer-groups` | `party.group.view` | same | none | same | none |
| `GET /api/v1/customer-groups/options` | `party.group.view` | same | none | same | none |
| `POST /api/v1/customer-groups` | `party.group.manage` | same | same | same | none |
| `PUT /api/v1/customer-groups/{id}` | `party.group.manage` | same | same | same | none |
| `GET /api/v1/parties/{id}/terms` | `party.supplier.view` or `party.customer.view` | same | none | same | none |
| `PUT /api/v1/parties/{id}/opening-balance` | `party.opening.manage` | same | same | same | none |
| `PUT /api/v1/parties/{id}/group` | `party.group.manage` | same | same | same | none |
| `PUT /api/v1/parties/{id}/discounts` | `party.discount.manage` | same | same | same | none |
| `GET /api/v1/parties/{id}/interest` | `party.supplier.view` or `party.customer.view` | same | none | same | none |
| `PUT /api/v1/parties/{id}/interest` | `party.interest.manage` | same | same | same | none |
| `GET /api/v1/parties/{id}/transport-defaults` | `party.supplier.view` or `party.customer.view` | same | none | same | none |
| `PUT /api/v1/parties/{id}/transport-defaults` | `party.transport.manage` | same | same | same | none |

### Tax details, reminders, WhatsApp consent and licence scans: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/parties/{id}/tax` | `party.supplier.view` or `party.customer.view` | same | none | same | none |
| `PUT /api/v1/parties/{id}/tax` | `party.tax.manage` | same | same | same | none |
| `PUT /api/v1/parties/{id}/udyam-certificate` | `party.tax.manage` | same | same (file) | same | none |
| `GET /api/v1/parties/{id}/udyam-certificate` | `party.supplier.view` or `party.customer.view` | same | none | same (file) | none |
| `DELETE /api/v1/parties/{id}/udyam-certificate` | `party.tax.manage` | same | none | same | none |
| `GET /api/v1/parties/{id}/reminders` | `party.supplier.view` or `party.customer.view` | same | none | same | none |
| `PUT /api/v1/parties/{id}/reminders` | `party.reminder.manage` | same | same | same | none |
| `DELETE /api/v1/parties/{id}/reminders` | `party.reminder.manage` | same | none | same | none |
| `PUT /api/v1/parties/{id}/whatsapp-consent` | `party.reminder.manage` or `party.customer.create` | same | same | same | none |
| `PUT /api/v1/parties/{partyId}/licences/{licenceId}/scan` | `party.supplier.create` or `party.customer.create` | same | same (file) | same | none |
| `GET /api/v1/parties/{partyId}/licences/{licenceId}/scan` | `party.supplier.view` or `party.customer.view` | same | none | same (file) | none |

### Role links and merge: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/parties/{id}/role-link` | `party.supplier.view` or `party.customer.view` | same | none | same | none |
| `POST /api/v1/party-role-links` | `party.rolelink.manage` | same | same | same | none |
| `DELETE /api/v1/party-role-links/{id}` | `party.rolelink.manage` | same | none | same | none |
| `GET /api/v1/parties/merge/candidates` | `party.record.merge` | same | same | same | none |
| `GET /api/v1/parties/merge/preview` | `party.record.merge` | same | same | same | none |
| `POST /api/v1/parties/merge` | `party.record.merge` | same | same | same | none |

### Credit terms and overrides: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `PUT /api/v1/credit/customers/{id}/terms` | `party.credit.manage` | same | same | same | none |
| `GET /api/v1/credit/customers/{id}/standing` | `party.outstanding.view` or `sales.order.manage` or `sales.invoice.create` | same | none | same | none |
| `GET /api/v1/credit/customers/{id}/history` | `party.outstanding.view` | same | none | same | none |
| `POST /api/v1/credit/customers/{id}/overrides` | `credit.override.grant` | same | same | same | none |
| `POST /api/v1/credit/customers/{id}/override-requests` | `approval.credit.request` | same | same | same | none |
| `GET /api/v1/credit/customers/{id}/overrides` | `party.outstanding.view` | same | none | same | none |
| `POST /api/v1/credit/customers/{id}/overrides/{overrideId}/revoke` | `credit.override.grant` | same | none | same | none |

### Registration links: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/party-registrations/options` | `party.registration.view` | same | none | same | none |
| `GET /api/v1/party-registrations` | `party.registration.view` | same | same | same | none |
| `GET /api/v1/party-registrations/{id}` | `party.registration.view` | same | none | same | none |
| `POST /api/v1/party-registrations` | `party.registration.manage` | same | same | same | none |
| `POST /api/v1/party-registrations/{id}/revoke` | `party.registration.manage` | same | none | same | none |
| `POST /api/v1/party-registrations/{id}/approve` | `party.registration.manage` | same | none | same | none |
| `POST /api/v1/party-registrations/{id}/reject` | `party.registration.manage` | same | same | same | none |
| `GET /api/v1/public/party-registration/{token}` | none (link token) | same | none | same | none |
| `POST /api/v1/public/party-registration/{token}` | none (link token) | same | same | same | none |

What a caller can notice in this module:

- A person with neither the supplier nor the customer view permission now gets 403 for an unknown party id; before, 404.
- `GET /api/v1/parties/{id}/role-link` with no link is still 404, now with the usual problem body
  (`PARTY_ROLE_LINK_NOT_FOUND`); before, the body was empty.
- `POST /api/v1/party-registrations/{id}/approve` also needs `party.customer.create`, as before.
- Clearing a party's reminders no longer sets their version back to 0.

The OpenAPI schema names and operation ids are kept, so `packages/api-client` should not change.
## payment

Where the table has several permissions, any one of them gets past the controller; the service then decides what that
person may see or do (a field collector sees only their own receipts).

### Bank accounts and supplier bank details: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/bank-accounts` | `payment.bank.view` | same | same | same | none |
| `POST /api/v1/bank-accounts` | `payment.bank.manage` | same | same | same | none |
| `PUT /api/v1/bank-accounts/{id}` | `payment.bank.manage` | same | same | same | none |
| `GET /api/v1/suppliers/{supplierId}/bank-account` | `party.supplier.view` | same | none | same | none |
| `PUT /api/v1/suppliers/{supplierId}/bank-account` | `party.bank.manage` | same | same | same | none |
| `POST /api/v1/suppliers/{supplierId}/bank-account/accounts` | `party.bank.manage` | same | same | same | none |
| `DELETE /api/v1/suppliers/{supplierId}/bank-account/accounts/{accountId}` | `party.bank.manage` | same | none | same | none |
| `POST /api/v1/suppliers/{supplierId}/bank-account/accounts/{accountId}/make-primary` | `party.bank.manage` or `party.bank.approve` | same | none | same | none |
| `POST /api/v1/suppliers/{supplierId}/bank-account/changes/{changeId}/approve` | `party.bank.approve` | same | none | same | none |
| `POST /api/v1/suppliers/{supplierId}/bank-account/changes/{changeId}/reject` | `party.bank.approve` | same | same | same | none |
| `POST /api/v1/suppliers/{supplierId}/bank-account/changes/{changeId}/withdraw` | `party.bank.manage` | same | none | same | none |

### Supplier payments: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/supplier-payments/options` | `payment.supplier.view` or `payment.supplier.manage` | same | none | same | none |
| `GET /api/v1/supplier-payments` | `payment.supplier.view` or `payment.supplier.manage` | same | same | same | none |
| `GET /api/v1/supplier-payments/{id}` | `payment.supplier.view` or `payment.supplier.manage` | same | none | same | none |
| `POST /api/v1/supplier-payments` | `payment.supplier.manage` | same | same | same | none |
| `POST /api/v1/supplier-payments/{id}/clear` | `payment.supplier.manage` | same | none | same | none |
| `POST /api/v1/supplier-payments/{id}/reverse` | `payment.supplier.manage` | same | same | same | none |

### Customer receipts and cheque bounces: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/customer-receipts/options` | `payment.customer.view` or `payment.customer.manage` or `payment.collection.record` | same | none | same | none |
| `GET /api/v1/customer-receipts/collect/customers` | `payment.collection.record` or `payment.customer.manage` | same | none | same | none |
| `GET /api/v1/customer-receipts/collect/customers/{customerId}/invoices` | `payment.collection.record` or `payment.customer.manage` | same | same | same | none |
| `GET /api/v1/customer-receipts` | `payment.customer.view` or `payment.customer.manage` or `payment.collection.record` | same | same | same | none |
| `GET /api/v1/customer-receipts/{id}` | `payment.customer.view` or `payment.customer.manage` or `payment.collection.record` | same | none | same | none |
| `POST /api/v1/customer-receipts` | `payment.customer.manage` or `payment.collection.record` | same | same | same | none |
| `POST /api/v1/customer-receipts/{id}/clear` | `payment.customer.manage` | same | none | same | none |
| `POST /api/v1/customer-receipts/{id}/reverse` | `payment.customer.manage` | same | same | same | none |
| `GET /api/v1/cheque-bounces/options` | `payment.customer.view` or `payment.customer.manage` | same | none | same | none |
| `GET /api/v1/cheque-bounces` | `payment.customer.view` or `payment.customer.manage` | same | same | same | none |
| `GET /api/v1/customer-receipts/{id}/bounce` | `payment.customer.view` or `payment.customer.manage` | same | none | same | none |
| `POST /api/v1/customer-receipts/{id}/bounce` | `payment.customer.manage` | same | same | same | none |

### Cheque formats, books and leaves: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/cheque-options` | `payment.cheque.view` | same | none | same | none |
| `GET /api/v1/cheque-formats` | `payment.cheque.view` | same | none | same | none |
| `POST /api/v1/cheque-formats` | `payment.cheque.manage` | same | same | same | none |
| `PUT /api/v1/cheque-formats/{id}` | `payment.cheque.manage` | same | same | same | none |
| `GET /api/v1/cheque-books` | `payment.cheque.view` | same | same | same | none |
| `POST /api/v1/cheque-books` | `payment.cheque.manage` | same | same | same | none |
| `GET /api/v1/cheque-books/{id}` | `payment.cheque.view` | same | none | same | none |
| `POST /api/v1/cheque-books/{id}/close` | `payment.cheque.manage` | same | none | same | none |
| `POST /api/v1/cheque-books/{id}/issue` | `payment.cheque.manage` | same | same | same | none |
| `POST /api/v1/cheque-leaves/{id}/clear` | `payment.cheque.manage` | same | none | same | none |
| `POST /api/v1/cheque-leaves/{id}/cancel` | `payment.cheque.manage` | same | same | same | none |
| `POST /api/v1/cheque-leaves/{id}/void` | `payment.cheque.manage` | same | same | same | none |
| `GET /api/v1/cheque-leaves/{id}/print` | `payment.cheque.view` | same | none | same | none |
| `GET /api/v1/cheques` | `payment.cheque.view` | same | same | same | none |

### Collection sheets: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/collection-sheets/options` | `payment.collection.view` | same | none | same | none |
| `GET /api/v1/collection-sheets` | `payment.collection.view` | same | same | same | none |
| `GET /api/v1/collection-sheets/report` | `payment.collection.view` | same | same | same | none |
| `GET /api/v1/collection-sheets/open-invoices` | `payment.collection.view` | same | same | same | none |
| `GET /api/v1/collection-sheets/{id}` | `payment.collection.view` | same | none | same | none |
| `POST /api/v1/collection-sheets` | `payment.collection.manage` | same | same | same | none |
| `POST /api/v1/collection-sheets/{id}/bills` | `payment.collection.manage` | same | same | same | none |
| `DELETE /api/v1/collection-sheets/{id}/bills/{lineId}` | `payment.collection.manage` | same | none | same | none |
| `POST /api/v1/collection-sheets/{id}/entries` | `payment.collection.manage` | same | same | same | none |
| `DELETE /api/v1/collection-sheets/{id}/entries/{entryId}` | `payment.collection.manage` | same | none | same | none |
| `POST /api/v1/collection-sheets/{id}/close` | `payment.collection.manage` | same | none | same | none |
| `POST /api/v1/collection-sheets/{id}/cancel` | `payment.collection.manage` | same | same | same | none |

### Payment provider, counter payments and online payments: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/payment-gateway` | `payment.gateway.manage` | same | none | same | none |
| `PUT /api/v1/payment-gateway` | `payment.gateway.manage` | same | same | same | none |
| `POST /api/v1/payment-gateway/webhook` | `payment.gateway.manage` | same | none | same | none |
| `POST /api/v1/payment-gateway/test` | `payment.gateway.manage` | same | none | same | none |
| `GET /api/v1/counter-payments/gateway` | `sales.bill.create` | same | none | same | none |
| `POST /api/v1/counter-payments` | `sales.bill.create` | same | same | same | none |
| `POST /api/v1/counter-payments/{id}/check` | `sales.bill.create` | same | none | same | none |
| `POST /api/v1/counter-payments/{id}/cancel` | `sales.bill.create` | same | none | same | none |
| `GET /api/v1/online-payments` | `payment.online.view` | same | same | same | none |
| `GET /api/v1/online-payments/{id}` | `payment.online.view` | same | none | same | none |
| `POST /api/v1/online-payments/{id}/check` | `payment.online.view` | same | none | same | none |
| `POST /api/v1/online-payments/{id}/refunds` | `payment.online.refund` | same | same | same | none |
| `POST /api/v1/public/payment-gateway/{hookId}/webhook` | none (signature) | same | same | none | none |

What a caller can notice in this module:

- The permission is checked first on every path, so a person without it gets 403 where an unknown id, a bad key or a
  missing `If-Match` used to answer 404, 400 or 428.
- A missing `If-Match` now answers 428 before the record is looked for, so an unknown id without it is 428, not 404.
- The provider's webhook, its signature check and its answers (204, 401, 400) are unchanged; it moved to a controller of
  its own because nobody is signed in there.

The OpenAPI schema names and operation ids are kept, so `packages/api-client` should not change.

## accounting

Where the table joins two permissions with "and", both are needed, as before: the answer shows more than the first one
alone allows to see.

### Chart of accounts and posting rules: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/accounting/chart` | `accounting.books.view` | same | none | same | none |
| `POST /api/v1/accounting/ledger-groups` | `accounting.ledger.manage` | same | same | same | none |
| `PUT /api/v1/accounting/ledgers/{id}/opening` | `accounting.opening.manage` | same | same | same | none |
| `PUT /api/v1/accounting/ledgers/{id}` | `accounting.ledger.manage` | same | same | same | none |
| `PUT /api/v1/accounting/ledger-groups/{id}` | `accounting.ledger.manage` | same | same | same | none |
| `PUT /api/v1/accounting/ledger-groups/{id}/parent` | `accounting.ledger.manage` | same | same | same | none |
| `DELETE /api/v1/accounting/ledger-groups/{id}` | `accounting.ledger.manage` | same | none | same | none |
| `GET /api/v1/accounting/posting-rules` | `accounting.posting.view` | same | none | same | none |
| `POST /api/v1/accounting/posting-rules` | `accounting.posting.manage` and `accounting.posting.view` | same | same | same | none |
| `DELETE /api/v1/accounting/posting-rules/{id}` | `accounting.posting.manage` and `accounting.posting.view` | same | none | same | none |

### Books, final accounts and opening check: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/accounting/ledgers` | `accounting.books.view` | same | same | same | none |
| `POST /api/v1/accounting/ledgers` | `accounting.ledger.manage` | same | same | same | none |
| `GET /api/v1/accounting/ledgers/{id}/entries` | `accounting.books.view` | same | same | same | none |
| `GET /api/v1/accounting/vouchers/{id}` | `accounting.books.view` | same | none | same | none |
| `GET /api/v1/accounting/trial-balance` | `accounting.books.view` | same | same | same | none |
| `GET /api/v1/accounting/cash-book` | `accounting.books.view` | same | same | same | none |
| `GET /api/v1/accounting/bank-book` | `accounting.books.view` | same | same | same | none |
| `GET /api/v1/accounting/day-book` | `accounting.books.view` | same | same | same | none |
| `GET /api/v1/accounting/final-accounts` | `accounting.books.view` | same | same | same | none |
| `GET /api/v1/accounting/opening-balance-check` | `accounting.opening.view` | same | none | same | none |

### Expenses, other income and the bank dashboard: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/accounting/cash-entries` | `accounting.books.view` | same | same | same | none |
| `POST /api/v1/accounting/cash-entries` | `accounting.ledger.manage` | same | same | same | none |
| `POST /api/v1/accounting/cash-entries/{id}/reverse` | `accounting.ledger.manage` | same | same | same | none |
| `GET /api/v1/accounting/bank-dashboard` | `accounting.books.view` | same | none | same | none |
| `GET /api/v1/accounting/bank-entries` | `accounting.books.view` | same | same | same | none |
| `POST /api/v1/accounting/bank-entries/clear` | `accounting.bankclear.manage` and `accounting.books.view` | same | same | same | none |
| `POST /api/v1/accounting/bank-entries/unclear` | `accounting.bankclear.manage` and `accounting.books.view` | same | same | same | none |

### Manual vouchers and year closing: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/accounting/journal/options` | `accounting.journal.view` | same | none | same | none |
| `GET /api/v1/accounting/journal` | `accounting.journal.view` | same | same | same | none |
| `POST /api/v1/accounting/journal` | `accounting.journal.manage` | same | same | same | none |
| `GET /api/v1/accounting/journal/{id}` | `accounting.journal.view` | same | none | same | none |
| `POST /api/v1/accounting/journal/{id}/reverse` | `accounting.journal.manage` | same | same | same | none |
| `GET /api/v1/accounting/journal/templates` | `accounting.journal.view` | same | none | same | none |
| `POST /api/v1/accounting/journal/templates` | `accounting.journal.manage` | same | same | same | none |
| `PUT /api/v1/accounting/journal/templates/{id}` | `accounting.journal.manage` | same | same | same | none |
| `GET /api/v1/year-closing/years` | `accounting.yearclose.view` | same | none | same | none |
| `POST /api/v1/year-closing/years` | `accounting.yearclose.manage` | same | same | same | none |
| `GET /api/v1/year-closing/years/{id}/closing` | `accounting.yearclose.view` | same | none | same | none |
| `POST /api/v1/year-closing/years/{id}/close` | `accounting.yearclose.manage` and `accounting.yearclose.view` | same | same | same | none |
| `POST /api/v1/year-closing/years/{id}/reopen` | `accounting.yearclose.reopen` and `accounting.yearclose.view` | same | same | same | none |

### Party adjustments and commission: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/accounting/party-adjustments` | `accounting.adjustment.view` | same | same | same | none |
| `GET /api/v1/accounting/party-adjustments/{id}` | `accounting.adjustment.view` | same | none | same | none |
| `GET /api/v1/accounting/party-adjustments/contra-available` | `accounting.adjustment.view` | same | same | same | none |
| `POST /api/v1/accounting/party-adjustments/contra` | `accounting.adjustment.manage` | same | same | same | none |
| `POST /api/v1/accounting/party-adjustments/interest-notes` | `accounting.adjustment.manage` | same | same | same | none |
| `POST /api/v1/accounting/party-adjustments/{id}/reverse` | `accounting.adjustment.manage` | same | same | same | none |
| `GET /api/v1/accounting/commission-vouchers` | `reporting.commission.view` | same | none | same | none |
| `POST /api/v1/accounting/commission-vouchers` | `accounting.commission.post` | same | same | same | none |
| `POST /api/v1/accounting/commission-vouchers/{id}/cancel` | `accounting.commission.post` | same | same | same | none |

### Fixed assets, loans, TDS and TCS, income tax: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/accounting/tax-sections` | `accounting.books.view` | same | none | same | none |
| `POST /api/v1/accounting/tax-sections` | `accounting.journal.manage` and `accounting.books.view` | same | same | same | none |
| `GET /api/v1/accounting/tax-deductions` | `accounting.books.view` | same | none | same | none |
| `POST /api/v1/accounting/tax-deductions` | `accounting.journal.manage` and `accounting.books.view` | same | same | same | none |
| `GET /api/v1/accounting/assets` | `accounting.books.view` | same | none | same | none |
| `POST /api/v1/accounting/assets` | `accounting.journal.manage` and `accounting.books.view` | same | same | same | none |
| `POST /api/v1/accounting/assets/{id}/depreciation/{fyYear}` | `accounting.journal.manage` and `accounting.books.view` | same | none | same | none |
| `GET /api/v1/accounting/loans` | `accounting.books.view` | same | none | same | none |
| `POST /api/v1/accounting/loans` | `accounting.journal.manage` and `accounting.books.view` | same | same | same | none |
| `POST /api/v1/accounting/loans/{id}/instalments/{number}` | `accounting.journal.manage` and `accounting.books.view` | same | none | same | none |
| `GET /api/v1/accounting/income-tax` | `accounting.incometax.view` | same | same | same | none |
| `PUT /api/v1/accounting/income-tax/estimate` | `accounting.incometax.manage` | same | same | same | none |
| `POST /api/v1/accounting/income-tax/payments` | `accounting.incometax.manage` | same | same | same | none |
| `DELETE /api/v1/accounting/income-tax/payments/{id}` | `accounting.incometax.manage` | same | none | same | none |

### Tally and Zoho Books: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/accounting/integrations/tally/masters` | `accounting.integration.export` | same | none | same | none |
| `GET /api/v1/accounting/integrations/tally/vouchers` | `accounting.integration.export` | same | same | same | none |
| `GET /api/v1/accounting/integrations/zoho` | `accounting.integration.manage` | same | none | same | none |
| `PUT /api/v1/accounting/integrations/zoho` | `accounting.integration.manage` | same | same | same | none |
| `POST /api/v1/accounting/integrations/zoho/sync` | `accounting.integration.manage` | same | same | same | none |

What a caller can notice in this module:

- The permission is checked first on every path, so a person without it gets 403 where an unknown id, a wrong value or a
  missing `If-Match` used to answer 404, 400 or 428.
- A missing `If-Match` now answers 428 before the record is looked for. The income-tax estimate still asks for it only
  when an estimate exists.
- A business that gave one of its own ledgers the code of a system ledger gets the system ledger under that code with
  `.S` added when it is first needed. It was a 500 before.
- A ledger beyond the first 1,000 of the list can be opened.
- `%` and `_` typed in a search are looked for as they are.
- Two first postings at once wait for each other instead of one of them failing.
- Placing a ledger in a group when the chart is first opened raises that ledger's version.

The OpenAPI schema names and operation ids are kept, so `packages/api-client` should not change.

## compliance

### Doctors and pharmacists: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/doctors` | `compliance.doctor.view` | same | same | same | none |
| `GET /api/v1/doctors/options` | `compliance.doctor.view` | same | none | same | none |
| `POST /api/v1/doctors` | `compliance.doctor.manage` | same | same | same | none |
| `PUT /api/v1/doctors/{id}` | `compliance.doctor.manage` | same | same | same | none |
| `GET /api/v1/pharmacists` | `compliance.pharmacist.view` | same | same | same | none |
| `GET /api/v1/pharmacists/options` | `compliance.pharmacist.view` | same | none | same | none |
| `GET /api/v1/pharmacists/{id}` | `compliance.pharmacist.view` | same | none | same | none |
| `POST /api/v1/pharmacists` | `compliance.pharmacist.manage` | same | same | same | none |
| `PUT /api/v1/pharmacists/{id}` | `compliance.pharmacist.manage` | same | same | same | none |

If two people link the same login to two pharmacists at the same moment, the second save now gets
`COMPLIANCE_PHARMACIST_LOGIN_TAKEN` (409); before, it was reported as `COMPLIANCE_PHARMACIST_REGISTRATION_TAKEN` (409).

### Banned drugs and ceiling prices: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/compliance/banned-drugs` | `compliance.banned.view` | same | same | same | none |
| `GET /api/v1/compliance/banned-drugs/options` | `compliance.banned.view` | same | none | same | none |
| `GET /api/v1/compliance/banned-drugs/check` | `compliance.banned.view` | same | same | same | none |
| `GET /api/v1/compliance/banned-drugs/matches` | `compliance.banned.view` | same | none | same | none |
| `POST /api/v1/compliance/banned-drugs/matches/dismiss` | `compliance.banned.manage` | same | same | none | none |
| `GET /api/v1/compliance/banned-drugs/{id}` | `compliance.banned.view` | same | none | same | none |
| `POST /api/v1/compliance/banned-drugs` | `compliance.banned.manage` | same | same | same | none |
| `POST /api/v1/compliance/banned-drugs/{id}/lift` | `compliance.banned.manage` | same | same | same | none |
| `GET /api/v1/compliance/ceiling-prices` | `compliance.ceiling.view` | same | same | same | none |
| `GET /api/v1/compliance/ceiling-prices/options` | `compliance.ceiling.view` | same | none | same | none |
| `GET /api/v1/compliance/ceiling-prices/check` | `compliance.ceiling.view` | same | same | same | none |
| `GET /api/v1/compliance/ceiling-prices/mrp-check` | `compliance.ceiling.view` | same | same | same | none |
| `POST /api/v1/compliance/ceiling-prices` | `compliance.ceiling.manage` | same | same | same | none |
| `POST /api/v1/compliance/ceiling-prices/{id}/end` | `compliance.ceiling.manage` | same | same | same | none |

If the same `Idempotency-Key` arrives twice at the same moment, the second request now waits and gets the first entry back
(200, `Idempotent-Replayed: true`). A lift or an end without `If-Match` answers 428 before the entry is looked for, as
before. An invalid price (422) is reported only to someone who may record prices; anyone else gets 403.

### Controlled stock, licence register, regulatory audit and restricted alerts: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/compliance/controlled-stock` | `compliance.register.view` | same | same | same | none |
| `GET /api/v1/compliance/controlled-stock/export` | `compliance.register.view` | same | same | same (file) | none |
| `GET /api/v1/licence-register/own` | `compliance.licence.view` | same | same | same | none |
| `GET /api/v1/licence-register/parties` | `compliance.licence.view` | same | same | same | none |
| `GET /api/v1/compliance/audit` | `compliance.audit.view` | same | same | same | none |
| `GET /api/v1/compliance/audit/pack` | `compliance.audit.view` | same | same | same (file) | none |
| `GET /api/v1/compliance/restricted-alerts` | `compliance.alerts.view` | same | same | same | none |
| `GET /api/v1/compliance/restricted-alerts/options` | `compliance.alerts.view` | same | none | same | none |
| `GET /api/v1/compliance/restricted-alerts/check` | `compliance.alerts.view` | same | same | same | none |

The inspection pack still leaves the schedule registers out for a person without `compliance.register.view`.
For everyone else the pack answered 400 `COMPLIANCE_ACCESS_PURPOSE_INVALID`; it now downloads, and the registers in it are
logged as opened for `LEGAL_INSPECTION`.

### Schedule registers, Schedule X and data retention: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/compliance/registers/options` | `compliance.register.view` | same | none | same | none |
| `GET /api/v1/compliance/registers/entries` | `compliance.register.view` | same | same | same | none |
| `GET /api/v1/compliance/registers/entries/export` | `compliance.register.view` | same | same | same (file) | none |
| `GET /api/v1/compliance/schedule-x` | `compliance.register.view` | same | none | same | none |
| `POST /api/v1/compliance/schedule-x/copies` | `compliance.register.manage` | same | same | same | none |
| `GET /api/v1/compliance/retention` | `compliance.retention.view` | same | none | same | none |
| `PUT /api/v1/compliance/retention/policies/{code}` | `compliance.retention.manage` | same | same | none | none |
| `POST /api/v1/compliance/retention/requests` | `compliance.retention.manage` | same | same | none | none |
| `POST /api/v1/compliance/retention/requests/{id}/decision` | `compliance.retention.manage` | same | same | none | none |

Without the permission, an invalid body or filter now gets 403 instead of 400. Two deletion requests for one customer at
the same moment: the second gets 409 `COMPLIANCE_DELETION_ALREADY_OPEN` instead of a general error.

### Stock destruction: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/stock-destructions/options` | `compliance.destruction.view` | same | none | same | none |
| `GET /api/v1/stock-destructions/candidates` | `compliance.destruction.manage` | same | same | same | none |
| `GET /api/v1/stock-destructions` | `compliance.destruction.view` | same | same | same | none |
| `GET /api/v1/stock-destructions/{id}` | `compliance.destruction.view` | same | none | same | none |
| `POST /api/v1/stock-destructions` | `compliance.destruction.manage` | same | same | same | none |
| `POST /api/v1/stock-destructions/{id}/cancel` | `compliance.destruction.manage` | same | same | same | none |

A cancel without `If-Match` answers 428 before the record is looked for.

### Customer health and patient history: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/customers/{customerId}/health` | `compliance.patient.read` | same | none | same | none |
| `POST /api/v1/customers/{customerId}/health/view` | `compliance.patient.read` | same | same | same | none |
| `PUT /api/v1/customers/{customerId}/health` | `compliance.patient.manage` | same | same | same | none |
| `DELETE /api/v1/customers/{customerId}/health` | `compliance.patient.manage` | same | none | same | none |
| `GET /api/v1/customers/{customerId}/prescription-history` | `compliance.patient.read` | same | same | same | none |

The history also needs `compliance.prescription.view`, checked in the service, because the controller annotation means any one of its permissions.

### Prescriptions and the billing gate: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/prescriptions` | `compliance.prescription.view` | same | same | same | none |
| `GET /api/v1/prescriptions/options` | `compliance.prescription.view` | same | none | same | none |
| `POST /api/v1/prescriptions` | `compliance.prescription.manage` | same | same | same | none |
| `GET /api/v1/prescriptions/{id}` | `compliance.prescription.read` | same | same | same | none |
| `GET /api/v1/prescriptions/{id}/billing` | `compliance.prescription.view` or `compliance.prescription.link` | same | none | same | none |
| `POST /api/v1/prescriptions/{id}/invoice-link` | `compliance.prescription.link` | same | same | same | none |
| `POST /api/v1/prescriptions/{id}/invoice-unlink` | `compliance.prescription.unlink` | same | same | same | none |
| `POST /api/v1/prescriptions/{id}/attachments` | `compliance.prescription.attach` | same | same (file) | same | none |
| `GET /api/v1/prescriptions/{id}/attachments/{attachmentId}/content` | `compliance.prescription.read` | same | same | same (file) | none |
| `GET /api/v1/prescriptions/policy` | `compliance.prescription.view` | same | none | same | none |
| `PUT /api/v1/prescriptions/policy/legal-hold` | `compliance.prescription.legalhold` | same | same | same | none |
| `POST /api/v1/compliance/prescription-gate/check` | `compliance.prescription.link` | same | same | same | none |

Without the permission, an invalid body or filter now gets 403 instead of 400. A `%` or `_` typed in the list search is taken literally.

Nothing is left to move in compliance.

## returns

### Supplier claims (`/api/v1/supplier-claims`): moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/supplier-claims` | `returns.claim.view` | same | none | same | none |
| `GET /api/v1/supplier-claims/options` | `returns.claim.manage` | same | none | same | none |
| `GET /api/v1/supplier-claims/{id}` | `returns.claim.view` | same | none | same | none |
| `POST /api/v1/supplier-claims` | `returns.claim.manage` | same | same | same | none |
| `PUT /api/v1/supplier-claims/{id}` | `returns.claim.manage` | same | same | same | none |
| `POST /api/v1/supplier-claims/{id}/submit` | `returns.claim.manage` | same | none | same | none |
| `POST /api/v1/supplier-claims/{id}/settle` | `returns.claim.manage` | same | same | same | none |
| `POST /api/v1/supplier-claims/{id}/reject` | `returns.claim.manage` | same | same | same | none |
| `POST /api/v1/supplier-claims/{id}/cancel` | `returns.claim.manage` | same | same | same | none |

Without `returns.claim.manage` an invalid body, or no `If-Match`, now gets 403 instead of 400 or 428. A change without `If-Match` gets 428 even when the claim does not exist (it was 404). A `%` or `_` typed in the search is taken literally, as before.

### Customer claims (`/api/v1/customer-claims`): moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/customer-claims` | `returns.customerclaim.view` | same | none | same | none |
| `GET /api/v1/customer-claims/options` | `returns.customerclaim.manage` | same | none | same | none |
| `GET /api/v1/customer-claims/{id}` | `returns.customerclaim.view` | same | none | same | none |
| `POST /api/v1/customer-claims` | `returns.customerclaim.manage` | same | same | same | none |
| `PUT /api/v1/customer-claims/{id}` | `returns.customerclaim.manage` | same | same | same | none |
| `POST /api/v1/customer-claims/{id}/resolve` | `returns.customerclaim.manage` | same | same | same | none |
| `POST /api/v1/customer-claims/{id}/reject` | `returns.customerclaim.manage` | same | same | same | none |
| `POST /api/v1/customer-claims/{id}/cancel` | `returns.customerclaim.manage` | same | same | same | none |

Without `returns.customerclaim.manage` an invalid body, or no `If-Match`, now gets 403 instead of 400 or 428. A change without `If-Match` gets 428 even when the claim does not exist (it was 404). A `%` or `_` typed in the search is taken literally, as before.

### Purchase returns (`/api/v1/purchase-returns`): moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/purchase-returns` | `returns.purchase.view` | same | none | same | none |
| `GET /api/v1/purchase-returns/options` | `returns.purchase.view` | same | none | same | none |
| `GET /api/v1/purchase-returns/{id}` | `returns.purchase.view` | same | none | same | none |
| `POST /api/v1/purchase-returns` | `returns.purchase.manage` | same | same | same | none |
| `POST /api/v1/purchase-returns/{id}/cancel` | `returns.purchase.manage` | same | same | same | none |
| `POST /api/v1/purchase-returns/{id}/post` | `returns.purchase.manage` | same | none | same | none |

Without `returns.purchase.manage` an invalid body, or no `If-Match`, now gets 403 instead of 400 or 428. Cancelling or posting without `If-Match` gets 428 even when the return does not exist (it was 404), and also when a posting is repeated with its `Idempotency-Key` (it was 200): send the `If-Match` of the first call again.

### Purchase debit notes (`/api/v1/purchase-debit-notes`): moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/purchase-debit-notes` | `returns.debitnote.view` | same | none | same | none |
| `GET /api/v1/purchase-debit-notes/options` | `returns.debitnote.view` | same | none | same | none |
| `GET /api/v1/purchase-debit-notes/{id}` | `returns.debitnote.view` | same | none | same | none |

### Rate-difference notes (`/api/v1/rate-notes`): moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/rate-notes` | `returns.ratenote.view` | same | none | same | none |
| `GET /api/v1/rate-notes/options` | `returns.ratenote.view` | same | none | same | none |
| `GET /api/v1/rate-notes/invoices` | `returns.ratenote.manage` | same | none | same | none |
| `GET /api/v1/rate-notes/invoices/{side}/{id}` | `returns.ratenote.manage` | same | none | same | none |
| `GET /api/v1/rate-notes/{side}/{id}` | `returns.ratenote.view` | same | none | same | none |
| `POST /api/v1/rate-notes` | `returns.ratenote.manage` | same | same | same | none |
| `POST /api/v1/rate-notes/{side}/{id}/cancel` | `returns.ratenote.manage` | same | same | same | none |

Without `returns.ratenote.manage` no `If-Match` now gets 403 instead of 428. Cancelling without `If-Match` gets 428 even when the note does not exist (it was 404). Repeating a request with its `Idempotency-Key` but without `invoiceId` gets 422 (it was 500).

### Replacements (`/api/v1/replacements`): moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/replacements` | `returns.replacement.view` | same | none | same | none |
| `GET /api/v1/replacements/options` | `returns.replacement.view` | same | none | same | none |
| `GET /api/v1/replacements/return-lines` | `returns.replacement.view` | same | none | same | none |
| `GET /api/v1/replacements/{id}` | `returns.replacement.view` | same | none | same | none |
| `GET /api/v1/replacements/{id}/invoices` | `returns.replacement.view` | same | none | same | none |
| `POST /api/v1/replacements` | `returns.replacement.manage` | same | same | same | none |
| `POST /api/v1/replacements/{id}/supplies` | `returns.replacement.manage` | same | same | same | none |
| `POST /api/v1/replacements/{id}/cancel` | `returns.replacement.manage` | same | same | same | none |

Without `returns.replacement.manage` an invalid body, or no `If-Match`, now gets 403 instead of 400 or 428. Supplying or cancelling without `If-Match` gets 428 even when the replacement does not exist (it was 404).

### Return inspections (`/api/v1/return-inspections`): moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/return-inspections` | `returns.inspection.view` | same | none | same | none |
| `GET /api/v1/return-inspections/options` | `returns.inspection.view` | same | none | same | none |
| `POST /api/v1/return-inspections/lines/{lineId}` | `returns.inspection.manage` | same | same | same | none |

Without `returns.inspection.manage` an invalid body, or no `If-Match`, now gets 403 instead of 400 or 428. Saving without `If-Match` gets 428 even when the line does not exist (it was 404).

### Sales credit notes (`/api/v1/sales-credit-notes`): moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/sales-credit-notes` | `returns.creditnote.view` | same | none | same | none |
| `GET /api/v1/sales-credit-notes/options` | `returns.creditnote.view` | same | none | same | none |
| `GET /api/v1/sales-credit-notes/{id}` | `returns.creditnote.view` | same | none | same | none |
| `GET /api/v1/sales-credit-notes/{id}/print` | `returns.creditnote.print` | same | none | same | none |
| `POST /api/v1/sales-credit-notes/{id}/prints` | `returns.creditnote.print` | same | none | same | none |

### Sales returns (`/api/v1/sales-returns`): moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/sales-returns` | `returns.sales.view` | same | none | same | none |
| `GET /api/v1/sales-returns/options` | `returns.sales.view` | same | none | same | none |
| `GET /api/v1/sales-returns/{id}` | `returns.sales.view` | same | none | same | none |
| `GET /api/v1/sales-returns/returnable-invoices` | `returns.sales.manage` | same | none | same | none |
| `GET /api/v1/sales-returns/returnable-invoices/{invoiceId}` | `returns.sales.manage` | same | none | same | none |
| `GET /api/v1/sales-returns/no-bill/goods` | `returns.sales.manage` | same | none | same | none |
| `POST /api/v1/sales-returns` | `returns.sales.manage` | same | same | same | none |
| `POST /api/v1/sales-returns/no-bill` | `returns.sales.manage` | same | same | same | none |
| `PUT /api/v1/sales-returns/{id}` | `returns.sales.manage` | same | same | same | none |
| `POST /api/v1/sales-returns/{id}/cancel` | `returns.sales.manage` | same | same | same | none |
| `POST /api/v1/sales-returns/{id}/post` | `returns.sales.manage` | same | same | same | none |

Posting a return without its bill still needs `returns.sales.nobill` too. Without `returns.sales.manage` an invalid body, or no `If-Match`, now gets 403 instead of 400 or 428. A change, cancel or post without `If-Match` gets 428 even when the return does not exist (it was 404). Two requests with the same `Idempotency-Key` at the same moment both get the one return.

Nothing is left to move in returns.

Prescriptions and their billing gate, controlled stock, customer health, patient history, licence register,
regulatory audit, restricted alerts, retention, schedule registers, Schedule X and stock destruction.

## pricing

### Price lists, margin rules and company discounts: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/price-lists` | `pricing.pricelist.view` | same | none | same | none |
| `POST /api/v1/price-lists` | `pricing.pricelist.manage` | same | same | same | none |
| `PUT /api/v1/price-lists/{id}` | `pricing.pricelist.manage` | same | same | same | none |
| `GET /api/v1/price-lists/{id}/items` | `pricing.pricelist.view` | same | same | same | none |
| `PUT /api/v1/price-lists/{id}/items/{itemId}` | `pricing.pricelist.manage` | same | same | none (204) | none |
| `DELETE /api/v1/price-lists/{id}/items/{itemId}` | `pricing.pricelist.manage` | same | none | none (204) | none |
| `GET /api/v1/price-rules` | `pricing.rule.view` | same | same | same | none |
| `POST /api/v1/price-rules` | `pricing.rule.manage` | same | same | same | none |
| `PUT /api/v1/price-rules/{id}` | `pricing.rule.manage` | same | same | same | none |
| `GET /api/v1/company-discounts` | `pricing.rule.view` | same | same | same | none |
| `POST /api/v1/company-discounts` | `pricing.rule.manage` | same | same | same | none |
| `PUT /api/v1/company-discounts/{id}` | `pricing.rule.manage` | same | same | same | none |

### Free-quantity schemes, trade schemes and discount policy: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/free-qty-schemes` | `pricing.scheme.view` | same | same | same | none |
| `GET /api/v1/free-qty-schemes/{id}` | `pricing.scheme.view` | same | none | same | none |
| `POST /api/v1/free-qty-schemes` | `pricing.scheme.manage` | same | same | same | none |
| `PUT /api/v1/free-qty-schemes/{id}` | `pricing.scheme.manage` | same | same | same | none |
| `GET /api/v1/trade-schemes` | `pricing.scheme.view` | same | same | same | none |
| `GET /api/v1/trade-schemes/{id}` | `pricing.scheme.view` | same | none | same | none |
| `POST /api/v1/trade-schemes` | `pricing.scheme.manage` | same | same | same | none |
| `PUT /api/v1/trade-schemes/{id}` | `pricing.scheme.manage` | same | same | same | none |
| `POST /api/v1/trade-schemes/evaluate` | `pricing.scheme.view` | same | same | same | none |
| `POST /api/v1/pricing/discount-policy/check` | `pricing.discount.evaluate` | same | same | same | none |

### Offers and coupons: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/offers` | `pricing.offer.view` | same | same | same | none |
| `GET /api/v1/offers/options` | `pricing.offer.view` | same | none | same | none |
| `GET /api/v1/offers/usage` | `pricing.offer.view` | same | same | same | none |
| `GET /api/v1/offers/{id}` | `pricing.offer.view` | same | none | same | none |
| `POST /api/v1/offers` | `pricing.offer.manage` | same | same | same | none |
| `PUT /api/v1/offers/{id}` | `pricing.offer.manage` | same | same | same | none |

What a caller can notice in this module:

- A change without a readable `If-Match` is now refused (428 or 400) before the record is looked up and the values are
  checked; before, an unknown id gave 404 and an invalid value 400 first.
- Adding or changing an offer needs only `pricing.offer.manage`; before, a person without `pricing.offer.view` was refused
  too. No built-in role has one without the other.

The OpenAPI schema names and operation ids are kept, so `packages/api-client` should not change.

## taxation

### Tax rates, HSN rates, registrations and GST rate changes: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/tax-rates` | `taxation.settings.manage` | same | same | same | none |
| `GET /api/v1/tax-rates/presets` | `taxation.settings.manage` | same | none | same | none |
| `POST /api/v1/tax-rates` | `taxation.settings.manage` | same | same | same | none |
| `PUT /api/v1/tax-rates/{id}` | `taxation.settings.manage` | same | same | same | none |
| `GET /api/v1/hsn-rates` | `taxation.settings.manage` | same | same | same | none |
| `GET /api/v1/hsn-rates/lookup` | `taxation.settings.manage` or `catalog.item.manage` | same | same | same | none |
| `POST /api/v1/hsn-rates` | `taxation.settings.manage` | same | same | same | none |
| `PUT /api/v1/hsn-rates/{id}` | `taxation.settings.manage` | same | same | same | none |
| `GET /api/v1/gst/registrations` | `taxation.settings.manage` | same | none | same | none |
| `GET /api/v1/gst/rate-changes` | `taxation.settings.manage` | same | same | same | none |
| `GET /api/v1/gst/rate-changes/{id}` | `taxation.settings.manage` | same | none | same | none |
| `POST /api/v1/gst/rate-changes/preview` | `taxation.settings.manage` | same | same | same | none |
| `POST /api/v1/gst/rate-changes` | `taxation.settings.manage` | same | same | same | none |

### HSN summary, invoice validation and transfer tax invoices: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/gst/hsn-summary` | `taxation.report.view` | same | same | same | none |
| `GET /api/v1/gst/hsn-summary/options` | `taxation.report.view` | same | none | same | none |
| `GET /api/v1/gst/validation/invoices` | `taxation.settings.manage` | same | same | same | none |
| `GET /api/v1/gst/validation/invoices/{id}` | `taxation.settings.manage` | same | none | same | none |
| `GET /api/v1/gst/validation/masters` | `taxation.settings.manage` | same | none | same | none |
| `GET /api/v1/stock-transfers/{id}/tax-invoice` | `inventory.transfer.view` | same | none | same | none |
| `POST /api/v1/stock-transfers/{id}/tax-invoice` | `inventory.transfer.manage` | same | none | same | none |
| `POST /api/v1/stock-transfers/{id}/tax-invoice/cancel` | `inventory.transfer.manage` | same | same | same | none |

### GST returns, credit, reconciliation, reverse charge and annual figures: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/gst/returns/summary` | `taxation.report.view` | same | same | same | none |
| `POST /api/v1/gst/returns/filings` | `taxation.return.manage` | same | same | same | none |
| `GET /api/v1/gst/returns/gstr1` | `taxation.report.view` | same | same | same | none |
| `GET /api/v1/gst/returns/gstr1/export` | `taxation.report.view` | same | same | same | none |
| `GET /api/v1/gst/returns/gstr3b` | `taxation.report.view` | same | same | same | none |
| `GET /api/v1/gst/returns/gstr3b/export` | `taxation.report.view` | same | same | same | none |
| `GET /api/v1/gst/returns/itc` | `taxation.report.view` | same | same | same | none |
| `PUT /api/v1/gst/returns/itc` | `taxation.return.manage` | same | same | same | none |
| `GET /api/v1/gst/returns/reconciliation` | `taxation.report.view` | same | same | same | none |
| `POST /api/v1/gst/returns/reconciliation` | `taxation.return.manage` | same | same | same | none |
| `GET /api/v1/gst/rcm` | `taxation.report.view` | same | same | same | none |
| `POST /api/v1/gst/rcm` | `taxation.return.manage` | same | same | same | none |
| `POST /api/v1/gst/rcm/{id}/cancel` | `taxation.return.manage` | same | same | same | none |
| `GET /api/v1/gst/ims` | `taxation.report.view` | same | same | same | none |
| `PUT /api/v1/gst/ims` | `taxation.return.manage` | same | same | same | none |
| `GET /api/v1/gst/gstr9` | `taxation.report.view` | same | same | same | none |
| `GET /api/v1/gst/gstr9/export` | `taxation.report.view` | same | same | same | none |
| `GET /api/v1/gst/composition` | `taxation.report.view` | same | same | same | none |
| `GET /api/v1/gst/composition/export` | `taxation.report.view` | same | same | same | none |

What a caller can notice in this module:

- Recording a filing needs only `taxation.return.manage`; before, a person without `taxation.report.view` was refused too.

The tax arithmetic, the GSTR files, the OpenAPI schema names and the operation ids are unchanged, so `packages/api-client`
should not change.

## sales

### Service items, card machines, document masters, customer sales setup and print designs: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/service-items` | `sales.bill.create` or `sales.service.manage` | same | none | same | none |
| `POST /api/v1/service-items` | `sales.service.manage` | same | same | same | none |
| `PUT /api/v1/service-items/{id}` | `sales.service.manage` | same | same | same | none |
| `GET /api/v1/card-terminals` | `sales.master.view` | same | none | same | none |
| `POST /api/v1/card-terminals` | `sales.master.manage` | same | same | same | none |
| `PUT /api/v1/card-terminals/{id}` | `sales.master.manage` | same | same | same | none |
| `GET /api/v1/document-masters/{kind}` | `sales.master.view` | same | none | same | none |
| `POST /api/v1/document-masters/{kind}` | `sales.master.manage` | same | same | same | none |
| `PUT /api/v1/document-masters/{kind}/{id}` | `sales.master.manage` | same | same | same | none |
| `GET /api/v1/customers/{customerId}/sales-setup` | `party.customer.view` | same | none | same | none |
| `PUT /api/v1/customers/{customerId}/sales-setup` | `party.customer.create` | same | same | same | none |
| `GET /api/v1/print-designs/options` | `sales.printdesign.view` | same | none | same | none |
| `GET /api/v1/print-designs/{docType}` | `sales.printdesign.view` | same | none | same | none |
| `PUT /api/v1/print-designs/{docType}` | `sales.printdesign.manage` | same | same | same | none |
| `DELETE /api/v1/print-designs/{docType}` | `sales.printdesign.manage` | same | none | same | none |
| `POST /api/v1/print-designs/{docType}/logo` | `sales.printdesign.manage` | same | none | same | none |
| `DELETE /api/v1/print-designs/{docType}/logo` | `sales.printdesign.manage` | same | none | same | none |
| `GET /api/v1/print-designs/{docType}/logo` | `sales.printdesign.view` or `sales.invoice.print` | same | none | same | none |

`GET /api/v1/service-items`: `sales.bill.create` opens the services in use, `active=false` needs `sales.service.manage`. Without the permission an unknown document master list now gets 403 instead of 404.

### Sub-stockists and sales targets: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/sub-stockists` | `sales.substockist.view` | same | none | same | none |
| `GET /api/v1/sub-stockists/{id}` | `sales.substockist.view` | same | none | same | none |
| `POST /api/v1/sub-stockists` | `sales.substockist.manage` | same | same | same | none |
| `PUT /api/v1/sub-stockists/{id}` | `sales.substockist.manage` | same | same | same | none |
| `GET /api/v1/sub-stockists/{id}/stock` | `sales.substockist.view` | same | none | same | none |
| `GET /api/v1/sub-stockists/{id}/supplies` | `sales.substockist.view` | same | none | same | none |
| `GET /api/v1/sub-stockists/{id}/claims` | `sales.substockist.view` | same | none | same | none |
| `GET /api/v1/sub-stockists/{id}/sales` | `sales.substockist.view` | same | none | same | none |
| `POST /api/v1/sub-stockists/{id}/sales` | `sales.substockist.manage` | same | same | same | none |
| `POST /api/v1/sub-stockists/{id}/sales/{saleId}/cancel` | `sales.substockist.manage` | same | same | same | none |
| `GET /api/v1/sub-stockists/{id}/settlements/preview` | `sales.substockist.view` | same | none | same | none |
| `GET /api/v1/sub-stockists/{id}/settlements` | `sales.substockist.view` | same | none | same | none |
| `POST /api/v1/sub-stockists/{id}/settlements` | `sales.substockist.manage` | same | same | same | none |
| `POST /api/v1/sub-stockists/{id}/settlements/{settlementId}/cancel` | `sales.substockist.manage` | same | same | same | none |
| `GET /api/v1/sales-targets` | `sales.target.view` | same | none | same | none |
| `GET /api/v1/sales-targets/leaderboard` | `sales.target.view` | same | none | same | none |
| `GET /api/v1/sales-targets/options` | `sales.target.view` | same | none | same | none |
| `GET /api/v1/sales-targets/{id}` | `sales.target.view` | same | none | same | none |
| `POST /api/v1/sales-targets` | `sales.target.manage` | same | same | same | none |
| `PUT /api/v1/sales-targets/{id}` | `sales.target.manage` | same | same | same | none |
| `DELETE /api/v1/sales-targets/{id}` | `sales.target.manage` | same | none | same | none |

### Routes, trips, scheme claims and the delivery fleet: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/wholesale-planning/routes` | `sales.challan.view` | same | none | same | none |
| `PUT /api/v1/wholesale-planning/routes/{id}/days` | `sales.challan.manage` | same | same | same | none |
| `PUT /api/v1/wholesale-planning/routes/{id}/retailers/{customerId}` | `sales.challan.manage` | same | none | same | none |
| `DELETE /api/v1/wholesale-planning/routes/{id}/retailers/{customerId}` | `sales.challan.manage` | same | none | same | none |
| `GET /api/v1/wholesale-planning/trips` | `sales.challan.view` | same | none | same | none |
| `POST /api/v1/wholesale-planning/trips` | `sales.challan.manage` | same | same | same | none |
| `POST /api/v1/wholesale-planning/trips/{id}/cancel` | `sales.challan.manage` | same | none | same | none |
| `GET /api/v1/wholesale-planning/scheme-claims` | `returns.claim.view` | same | none | same | none |
| `POST /api/v1/wholesale-planning/scheme-claims` | `returns.claim.manage` | same | same | same | none |
| `POST /api/v1/wholesale-planning/scheme-claims/{id}/settle` | `returns.claim.manage` | same | same | same | none |
| `GET /api/v1/sales/fleet` | `sales.fleet.view` | same | none | same | none |
| `GET /api/v1/sales/fleet/performance` | `sales.fleet.view` | same | none | same | none |
| `POST /api/v1/sales/fleet/vehicles` | `sales.fleet.manage` | same | same | same | none |
| `PUT /api/v1/sales/fleet/vehicles/{id}` | `sales.fleet.manage` | same | same | same | none |
| `POST /api/v1/sales/fleet/shifts` | `sales.fleet.manage` | same | same | same | none |
| `PUT /api/v1/sales/fleet/shifts/{id}` | `sales.fleet.manage` | same | same | same | none |
| `POST /api/v1/sales/fleet/zones` | `sales.fleet.manage` | same | same | same | none |
| `PUT /api/v1/sales/fleet/zones/{id}` | `sales.fleet.manage` | same | same | same | none |
| `POST /api/v1/sales/fleet/riders` | `sales.fleet.manage` | same | same | same | none |
| `PUT /api/v1/sales/fleet/riders/{id}` | `sales.fleet.manage` | same | same | same | none |

The changes to routes, trips and scheme claims answer with the whole list, so they also need the view permission, as before.

### Home delivery, order tracking and dispatch checks: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/sales/delivery` | `sales.delivery.view` | same | none | same | none |
| `GET /api/v1/sales/delivery/quote` | `sales.delivery.view` | same | none | same | none |
| `POST /api/v1/sales/delivery/riders` | `sales.delivery.manage` | same | same | same | none |
| `PUT /api/v1/sales/delivery/riders/{id}` | `sales.delivery.manage` | same | same | same | none |
| `POST /api/v1/sales/delivery/orders` | `sales.delivery.manage` | same | same | same | none |
| `POST /api/v1/sales/delivery/orders/{id}/status` | `sales.delivery.manage` | same | same | same | none |
| `POST /api/v1/sales/delivery/orders/{id}/tracking-link` | `sales.delivery.manage` | same | none | same | none |
| `POST /api/v1/sales/delivery/riders/{id}/location-link` | `sales.delivery.manage` | same | none | same | none |
| `POST /api/v1/sales/delivery/settlements` | `sales.delivery.settle` | same | same | same | none |
| `GET /api/v1/public/delivery/tracking/{token}` | none, the token is the key | same | none | same | none |
| `GET /api/v1/public/delivery/riders/{token}` | none, the token is the key | same | none | same | none |
| `POST /api/v1/public/delivery/riders/{token}` | none, the token is the key | same | same | same | none |
| `DELETE /api/v1/public/delivery/riders/{token}` | none, the token is the key | same | none | same | none |
| `GET /api/v1/dispatch-checks` | `sales.dispatch-check.view` | same | none | same | none |
| `GET /api/v1/dispatch-checks/{id}` | `sales.dispatch-check.view` | same | none | same | none |
| `GET /api/v1/dispatch-checks/by-challan/{challanId}` | `sales.dispatch-check.view` | same | none | same | none |
| `POST /api/v1/dispatch-checks/by-challan/{challanId}` | `sales.dispatch-check.manage` | same | none | same | none |
| `POST /api/v1/dispatch-checks/{id}/scans` | `sales.dispatch-check.manage` | same | same | same | none |
| `DELETE /api/v1/dispatch-checks/{id}/scans/{scanId}` | `sales.dispatch-check.manage` | same | none | same | none |
| `POST /api/v1/dispatch-checks/{id}/complete` | `sales.dispatch-check.manage` | same | none | same | none |

### Gift vouchers and counter shifts: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/gift-vouchers` | `sales.voucher.view` | same | none | same | none |
| `GET /api/v1/gift-vouchers/options` | `sales.voucher.view` | same | none | same | none |
| `GET /api/v1/gift-vouchers/usable` | `sales.bill.create` | same | none | same | none |
| `GET /api/v1/gift-vouchers/{id}` | `sales.voucher.view` | same | none | same | none |
| `POST /api/v1/gift-vouchers` | `sales.voucher.manage` | same | same | same | none |
| `POST /api/v1/gift-vouchers/check` | `sales.bill.create` | same | same | same | none |
| `POST /api/v1/gift-vouchers/{id}/refund` | `sales.voucher.manage` | same | same | same | none |
| `PUT /api/v1/gift-vouchers/{id}/expiry` | `sales.voucher.manage` | same | same | same | none |
| `POST /api/v1/gift-vouchers/{id}/close` | `sales.voucher.manage` | same | none | same | none |
| `GET /api/v1/sales/cash-shifts/options` | `sales.shift.view` | same | none | same | none |
| `GET /api/v1/sales/cash-shifts` | `sales.shift.view` | same | none | same | none |
| `GET /api/v1/sales/cash-shifts/current` | `sales.shift.view` | same | none | same | none |
| `GET /api/v1/sales/cash-shifts/{id}` | `sales.shift.view` | same | none | same | none |
| `GET /api/v1/sales/cash-shifts/{id}/transactions` | `sales.shift.view` | same | none | same | none |
| `POST /api/v1/sales/cash-shifts` | `sales.shift.manage` | same | same | same | none |
| `POST /api/v1/sales/cash-shifts/{id}/close` | `sales.shift.manage` | same | same | same | none |

### Quotations and sales orders: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/sales/quotations/options` | `sales.quotation.view` | same | none | same | none |
| `GET /api/v1/sales/quotations` | `sales.quotation.view` | same | none | same | none |
| `GET /api/v1/sales/quotations/{id}` | `sales.quotation.view` | same | none | same | none |
| `POST /api/v1/sales/quotations` | `sales.quotation.manage` | same | same | same | none |
| `POST /api/v1/sales/quotations/{id}/cancel` | `sales.quotation.manage` | same | same | same | none |
| `POST /api/v1/sales/quotations/{id}/convert` | `sales.quotation.manage` | same | same | same | none |
| `GET /api/v1/sales-orders/sources` | `sales.order.view` | same | none | same | none |
| `GET /api/v1/sales-orders` | `sales.order.view` | same | none | same | none |
| `GET /api/v1/sales-orders/options` | `sales.order.manage` | same | none | same | none |
| `GET /api/v1/sales-orders/customer-terms/{customerId}` | `sales.order.manage` | same | none | same | none |
| `GET /api/v1/sales-orders/customer-terms/{customerId}/rate` | `sales.order.manage` | same | none | same | none |
| `GET /api/v1/sales-orders/{id}` | `sales.order.view` | same | none | same | none |
| `POST /api/v1/sales-orders` | `sales.order.manage` | same | same | same | none |
| `PUT /api/v1/sales-orders/{id}` | `sales.order.manage` | same | same | same | none |
| `POST /api/v1/sales-orders/{id}/confirm` | `sales.order.manage` | same | none | same | none |
| `POST /api/v1/sales-orders/{id}/cancel` | `sales.order.manage` | same | same | same | none |
| `GET /api/v1/sales-orders/pending` | `sales.order.view` | same | none | same | none |
| `GET /api/v1/sales-orders/{id}/pick-list` | `sales.order.fulfil` | same | none | same | none |
| `POST /api/v1/sales-orders/{id}/invoice` | `sales.order.fulfil` | same | same | same | none |

### Delivery challans: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/delivery-challans` | `sales.challan.view` | same | none | same | none |
| `GET /api/v1/delivery-challans/options` | `sales.challan.manage` | same | none | same | none |
| `GET /api/v1/delivery-challans/pending/{orderId}` | `sales.challan.manage` | same | none | same | none |
| `GET /api/v1/delivery-challans/{id}` | `sales.challan.view` | same | none | same | none |
| `POST /api/v1/delivery-challans` | `sales.challan.manage` | same | same | same | none |
| `POST /api/v1/delivery-challans/{id}/dispatch` | `sales.challan.manage` | same | same | same | none |
| `POST /api/v1/delivery-challans/{id}/lr` | `sales.challan.manage` | same | same | same | none |
| `POST /api/v1/delivery-challans/{id}/deliver` | `sales.challan.manage` | same | same | same | none |
| `POST /api/v1/delivery-challans/{id}/cancel` | `sales.challan.manage` | same | same | same | none |
| `GET /api/v1/delivery-challans/{id}/invoice-plan` | `sales.order.fulfil` | same | none | same | none |
| `POST /api/v1/delivery-challans/invoice` | `sales.order.fulfil` | same | same | same | none |
| `GET /api/v1/delivery-challans/{id}/parcels` | `sales.challan.view` | same | none | same | none |
| `PUT /api/v1/delivery-challans/{id}/parcels` | `sales.challan.manage` | same | same | same | none |
| `GET /api/v1/delivery-challans/tracking` | `sales.challan.view` | same | none | same | none |
| `GET /api/v1/delivery-challans/pod-report` | `sales.challan.view` | same | none | same | none |

### E-way bills, e-invoice list and GST provider: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/eway-bills/options` | `sales.eway.view` | same | none | same | none |
| `GET /api/v1/eway-bills` | `sales.eway.view` | same | none | same | none |
| `GET /api/v1/eway-bills/readiness` | `sales.eway.view` | same | none | same | none |
| `GET /api/v1/eway-bills/{id}` | `sales.eway.view` | same | none | same | none |
| `POST /api/v1/eway-bills` | `sales.eway.manage` | same | same | same | none |
| `PUT /api/v1/eway-bills/{id}` | `sales.eway.manage` | same | same | same | none |
| `POST /api/v1/eway-bills/{id}/generated` | `sales.eway.manage` | same | same | same | none |
| `POST /api/v1/eway-bills/{id}/cancel` | `sales.eway.manage` | same | same | same | none |
| `GET /api/v1/eway-bills/export` | `sales.eway.manage` | same | none | same | none |
| `GET /api/v1/gst/e-invoices` | `sales.invoice.view` | same | none | same | none |
| `POST /api/v1/gst/e-invoices/generate` | `sales.invoice.einvoice` | same | same | same | none |
| `GET /api/v1/gst-provider` | `sales.gsp.manage` | same | none | same | none |
| `PUT /api/v1/gst-provider` | `sales.gsp.manage` | same | same | same | none |
| `POST /api/v1/gst-provider/test` | `sales.gsp.manage` | same | none | same | none |
| `POST /api/v1/gst-provider/eway-bills/{id}` | `sales.eway.manage` | same | none | same | none |

`POST /gst-provider/eway-bills/{id}` also needs `sales.eway.view`, as before: its answer shows the bill.

### Held bills, rate check and retail dashboard: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/sales/held-bills` | `sales.held.view` | same | none | same | none |
| `GET /api/v1/sales/held-bills/{id}` | `sales.held.view` | same | none | same | none |
| `POST /api/v1/sales/held-bills` | `sales.held.manage` | same | same | same | none |
| `POST /api/v1/sales/held-bills/{id}/discard` | `sales.held.manage` | same | none | same | none |
| `GET /api/v1/pricing/rate-check` | `pricing.rule.view` | same | none | same | none |
| `GET /api/v1/dashboard/retail` | `sales.dashboard.view` | same | none | same | none |

`POST /sales/held-bills/{id}/discard`: a missing or unreadable `If-Match` is now answered (428 or 400) before the bill is looked up.
Holding or discarding a bill for an online order still needs `sales.held.view` and `sales.held.manage`, as before.

### Counter bills and offline billing: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/pos/options` | `sales.bill.create` | same | none | same | none |
| `GET /api/v1/pos/items` | `sales.bill.create` | same | none | same | none |
| `GET /api/v1/pos/items/{itemId}/substitutes` | `sales.bill.create` | same | none | same | none |
| `GET /api/v1/pos/customers/{partyId}/last-bill` | `sales.bill.create` | same | none | same | none |
| `GET /api/v1/pos/customers/{partyId}/last-rates` | `sales.bill.create` | same | none | same | none |
| `POST /api/v1/pos/quote` | `sales.bill.create` | same | same | same | none |
| `POST /api/v1/pos/bills` | `sales.bill.create` | same | same | same | none |
| `GET /api/v1/pos/doctors` | `sales.bill.create` | same | none | same | none |
| `POST /api/v1/pos/conversions` | `sales.bill.convert` | same | same | same | none |
| `POST /api/v1/pos/safety` | `sales.bill.create` | same | same | same | none |
| `GET /api/v1/pos/unknown-barcode` | `sales.bill.create` | same | none | same | none |
| `GET /api/v1/pos/repeat-walk-ins` | `sales.bill.create` | same | none | same | none |
| `POST /api/v1/pos/offline-bills` | `sales.bill.create` or `returns.sales.manage` | same | same | same | none |
| `GET /api/v1/pos/offline-bills` | `sync.device.view` | same | none | same | none |
| `POST /api/v1/pos/offline-bills/{id}/retry` | `sync.device.manage` | same | none | same | none |
| `POST /api/v1/pos/offline-bills/{id}/dismiss` | `sync.device.manage` | same | same | same | none |
| `GET /api/v1/pos/offline-catalogue` | `sales.bill.create` | same | none | same | none |
| `POST /api/v1/pos/offline-catalogue/changes` | `sales.bill.create` | same | same | same | none |

`POST /pos/offline-bills` needs `sales.bill.create` for a bill and `returns.sales.manage` for a return, as before: which one depends on the document.
`POST /pos/conversions` also needs `sales.bill.create`, and `POST /pos/offline-bills/{id}/retry` the permission of the document, as before.
Two requests with one `Idempotency-Key` at the same moment: the second now waits and gets the first one's bill (200) instead of 409 `COMMON_IDEMPOTENCY_IN_PROGRESS`.

### Sales invoices, printing and wholesale invoices: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/sales/invoices/print-options` | `sales.invoice.view` | same | none | same | none |
| `POST /api/v1/sales/invoices` | `sales.invoice.create` | same | same | same | none |
| `POST /api/v1/sales/invoices/{id}/post` | `sales.invoice.post` | same | none | same | none |
| `GET /api/v1/sales/invoices` | `sales.invoice.view` | same | none | same | none |
| `GET /api/v1/sales/invoices/{id}` | `sales.invoice.view` | same | none | same | none |
| `POST /api/v1/sales/invoices/{id}/label-prints` | `sales.invoice.print` | same | same | same | none |
| `GET /api/v1/sales/invoices/{id}/print` | `sales.invoice.print` | same | none | same | none |
| `POST /api/v1/sales/invoices/{id}/prints` | `sales.invoice.print` | same | same | same | none |
| `GET /api/v1/public/invoice-verification/{token}` | none, the token is the key | same | none | same | none |
| `GET /api/v1/wholesale/invoices/options` | `sales.invoice.view` | same | none | same | none |
| `GET /api/v1/wholesale/invoices/{id}` | `sales.invoice.view` | same | none | same | none |
| `PUT /api/v1/wholesale/invoices/{id}/dispatch` | `sales.invoice.dispatch` | same | same | same | none |
| `POST /api/v1/wholesale/invoices/{id}/einvoice` | `sales.invoice.einvoice` | same | none | same | none |
| `POST /api/v1/wholesale/invoices/{id}/einvoice/cancel` | `sales.invoice.einvoice` | same | same | same | none |

`PUT /wholesale/invoices/{id}/dispatch` and the two e-invoice actions also need `sales.invoice.view`, as before.
The first save of the dispatch details still needs no `If-Match`; one that is sent but unreadable is now 400 `COMMON_IF_MATCH_INVALID` instead of ignored.
Two `POST /sales/invoices` with one `Idempotency-Key` at the same moment: the second now waits and gets the first one's invoice (200).

Nothing is left to move in sales.

## purchase

Where the table joins two permissions with "and", both are needed, as before.

### Purchase orders and their emails: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/purchase-orders` | `purchase.order.view` | same | same | same | none |
| `GET /api/v1/purchase-orders/options` | `purchase.order.manage` | same | none | same | none |
| `GET /api/v1/purchase-orders/{id}` | `purchase.order.view` | same | none | same | none |
| `POST /api/v1/purchase-orders` | `purchase.order.manage` | same | same | same | none |
| `PUT /api/v1/purchase-orders/{id}` | `purchase.order.manage` | same | same | same | none |
| `GET /api/v1/purchase-orders/{id}/emails` | `purchase.order.view` | same | none | same | none |
| `POST /api/v1/purchase-orders/{id}/email` | `purchase.order.manage` and `purchase.order.view` | same | none | same | none |
| `POST /api/v1/purchase-orders/{id}/issue` | `purchase.order.manage` | same | none | same | none |
| `POST /api/v1/purchase-orders/{id}/cancel` | `purchase.order.manage` | same | same | same | none |
| `GET /api/v1/purchase-orders/pending-lines` | `purchase.order.view` | same | same | same | none |

### Goods receipts and check-in: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/goods-receipts` | `purchase.grn.view` | same | same | same | none |
| `GET /api/v1/goods-receipts/options` | `purchase.grn.manage` | same | none | same | none |
| `GET /api/v1/goods-receipts/{id}` | `purchase.grn.view` | same | none | same | none |
| `POST /api/v1/goods-receipts` | `purchase.grn.manage` | same | same | same | none |
| `PUT /api/v1/goods-receipts/{id}` | `purchase.grn.manage` | same | same | same | none |
| `POST /api/v1/goods-receipts/{id}/cancel` | `purchase.grn.manage` | same | same | same | none |
| `GET /api/v1/grn-checks` | `purchase.grn-check.view` | same | same | same | none |
| `GET /api/v1/grn-checks/{id}` | `purchase.grn-check.view` | same | none | same | none |
| `GET /api/v1/grn-checks/by-receipt/{receiptId}` | `purchase.grn-check.view` | same | none | same | none |
| `POST /api/v1/grn-checks/by-receipt/{receiptId}` | `purchase.grn-check.manage` | same | none | same | none |
| `POST /api/v1/grn-checks/{id}/scans` | `purchase.grn-check.manage` | same | same | same | none |
| `DELETE /api/v1/grn-checks/{id}/scans/{scanId}` | `purchase.grn-check.manage` | same | none | same | none |
| `POST /api/v1/grn-checks/{id}/complete` | `purchase.grn-check.manage` | same | none | same | none |

### Purchase bills and attachments: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/purchase-invoices` | `purchase.invoice.view` | same | same | same | none |
| `POST /api/v1/purchase-invoices` | `purchase.invoice.create` | same | same | same | none |
| `GET /api/v1/purchase-invoices/{id}` | `purchase.invoice.view` | same | none | same | none |
| `POST /api/v1/purchase-invoices/{id}/post` | `purchase.invoice.post` | same | none | same | none |
| `POST /api/v1/purchase-invoices/{id}/reverse` | `purchase.invoice.reverse` | same | same | same | none |
| `GET /api/v1/purchase-invoices/{invoiceId}/attachments` | `purchase.invoice.view` | same | none | same | none |
| `POST /api/v1/purchase-invoices/{invoiceId}/attachments` | `purchase.invoice.create` | same | same | same | none |
| `GET /api/v1/purchase-invoices/{invoiceId}/attachments/{attachmentId}` | `purchase.invoice.view` | same | none | same | none |
| `DELETE /api/v1/purchase-invoices/{invoiceId}/attachments/{attachmentId}` | `purchase.invoice.create` | same | none | same | none |
| `GET /api/v1/dashboard/purchase` | `purchase.dashboard.view` | same | none | same | none |

### Purchase import and the email inbox: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/purchase-import/mappings/{supplierId}` | `purchase.import.manage` | same | none | same | none |
| `PUT /api/v1/purchase-import/mappings/{supplierId}` | `purchase.import.manage` | same | same | same | none |
| `GET /api/v1/purchase-inbox` | `purchase.inbox.manage` | same | none | same | none |
| `PUT /api/v1/purchase-inbox` | `purchase.inbox.manage` | same | same | same | none |
| `GET /api/v1/purchase-inbox/bills` | `purchase.inbox.manage` | same | same | same | none |
| `GET /api/v1/purchase-inbox/bills/{id}` | `purchase.inbox.manage` | same | none | same | none |
| `GET /api/v1/purchase-inbox/bills/{id}/file` | `purchase.inbox.manage` | same | none | same | none |
| `POST /api/v1/purchase-inbox/bills/{id}/review` | `purchase.inbox.manage` and `purchase.invoice.create` | same | same | same | none |
| `POST /api/v1/purchase-inbox/bills/{id}/dismiss` | `purchase.inbox.manage` | same | none | same | none |
| `POST /api/v1/public/purchase-inbox/mail` | none (the mail provider's secret) | same | same | same | none |

### Supplier prices, rate contracts and price lists: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/suppliers/{supplierId}/prices` | `purchase.supplierprice.view` | same | same | same | none |
| `PUT /api/v1/suppliers/{supplierId}/prices/{itemId}` | `purchase.supplierprice.manage` | same | same | same | none |
| `DELETE /api/v1/suppliers/{supplierId}/prices/{itemId}` | `purchase.supplierprice.manage` | same | none | same | none |
| `GET /api/v1/rate-contracts` | `purchase.ratecontract.view` | same | same | same | none |
| `POST /api/v1/rate-contracts` | `purchase.ratecontract.manage` | same | same | same | none |
| `PUT /api/v1/rate-contracts/{id}` | `purchase.ratecontract.manage` | same | same | same | none |
| `DELETE /api/v1/rate-contracts/{id}` | `purchase.ratecontract.manage` | same | none | same | none |
| `GET /api/v1/purchase/price-analysis/items` | `purchase.supplierprice.view` | same | same | same | none |
| `GET /api/v1/purchase/price-analysis/items/{itemId}` | `purchase.supplierprice.view` | same | same | same | none |
| `GET /api/v1/supplier-offers/lists` | `purchase.offer.manage` | same | none | same | none |
| `PUT /api/v1/supplier-offers/lists/{supplierId}` | `purchase.offer.manage` | same | same | same | none |
| `GET /api/v1/supplier-offers/lists/{supplierId}/lines` | `purchase.offer.manage` | same | same | same | none |
| `DELETE /api/v1/supplier-offers/lists/{supplierId}` | `purchase.offer.manage` | same | none | same | none |
| `POST /api/v1/supplier-offers/lines/{id}/match` | `purchase.offer.manage` | same | same | same | none |

### Indents, short book and stock requests: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/indents/options` | `purchase.indent.view` | same | none | same | none |
| `GET /api/v1/indents` | `purchase.indent.view` | same | same | same | none |
| `GET /api/v1/indents/outlet-status` | `purchase.indent.view` | same | none | same | none |
| `GET /api/v1/indents/suggestions` | `purchase.indent.manage` | same | same | same | none |
| `GET /api/v1/indents/consolidation` | `purchase.indent.consolidate` | same | same | same | none |
| `GET /api/v1/indents/{id}` | `purchase.indent.view` | same | none | same | none |
| `POST /api/v1/indents` | `purchase.indent.manage` | same | same | same | none |
| `PUT /api/v1/indents/{id}` | `purchase.indent.manage` | same | same | same | none |
| `POST /api/v1/indents/{id}/submit` | `purchase.indent.manage` | same | none | same | none |
| `POST /api/v1/indents/{id}/cancel` | `purchase.indent.manage` | same | same | same | none |
| `POST /api/v1/indents/consolidation/purchase-order` | `purchase.indent.consolidate` and `purchase.order.manage` | same | same | same | none |
| `POST /api/v1/indents/consolidation/transfer` | `purchase.indent.consolidate` | same | same | same | none |
| `POST /api/v1/indents/lines/{lineId}/decline` | `purchase.indent.consolidate` | same | same | same | none |
| `GET /api/v1/reorder/suggestions` | `purchase.reorder.view` | same | same | same | none |
| `GET /api/v1/reorder/suggestions/export` | `purchase.reorder.view` | same | same | same | none |
| `GET /api/v1/short-book` | `purchase.reorder.view` | same | same | same | none |
| `POST /api/v1/short-book` | `purchase.reorder.manage` | same | same | same | none |
| `POST /api/v1/short-book/{id}/close` | `purchase.reorder.manage` | same | same | same | none |
| `GET /api/v1/stock-requests/options` | `crm.stockrequest.view` | same | none | same | none |
| `GET /api/v1/stock-requests` | `crm.stockrequest.view` | same | same | same | none |
| `POST /api/v1/stock-requests` | `crm.stockrequest.manage` | same | same | same | none |
| `POST /api/v1/stock-requests/check` | `crm.stockrequest.manage` | same | none | same | none |
| `POST /api/v1/stock-requests/{id}/fulfil` | `crm.stockrequest.manage` | same | none | same | none |
| `POST /api/v1/stock-requests/{id}/cancel` | `crm.stockrequest.manage` | same | same | same | none |

What a caller can notice in this module:

- The permission is checked first on every path, so a person without it gets 403 where an unknown id, a wrong value or a
  missing `If-Match` used to answer 404, 400 or 428.
- A missing `If-Match` now answers 428 before the record is looked for.
- The totals of one medicine's price analysis count every medicine; before, a medicine beyond the first 200 found showed
  none.
- Two creates at once with the same `Idempotency-Key`, two bills with the same supplier number, and two people asking for
  the same medicine wait for each other: the second gets the usual answer instead of failing.
- `%` and `_` typed in a search are looked for as they are.

The OpenAPI schema names and operation ids are kept, so `packages/api-client` should not change.
