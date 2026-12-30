# Endpoint changes: move to the DTO, mapper and JPA request flow

Every endpoint moved to the flow below, and what a caller will notice. Update it in the same PR as the code.

```
JSON -> Request DTO -> Controller -> Service -> Mapper -> Entity -> Repository -> PostgreSQL
JSON <- Response DTO <- Controller <- Service <- Mapper <- Entity or projection
```

**Status:** Brands passed `BrandIntegrationTest` on 30-12-2026. Everything else is compiled only: the full automated tests run
once every module has moved.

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
