import type { Warehouse, WarehouseRequest } from "@meno/api-client";
import type { WarehouseForm } from "@meno/validation";

export const emptyWarehouseForm: WarehouseForm = { branchId: "", code: "", name: "", coldRoom: false, active: true };

export const warehouseToForm = (w: Warehouse): WarehouseForm => ({ branchId: w.branchId ?? "", code: w.code ?? "", name: w.name ?? "", coldRoom: Boolean(w.coldRoom), active: Boolean(w.active) });

export const formToWarehouseRequest = (v: WarehouseForm): WarehouseRequest => ({ branchId: v.branchId, code: v.code.trim(), name: v.name.trim(), coldRoom: v.coldRoom, active: v.active });
