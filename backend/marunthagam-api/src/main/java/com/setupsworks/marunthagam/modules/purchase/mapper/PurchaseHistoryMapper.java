package com.setupsworks.marunthagam.modules.purchase.mapper;

import com.setupsworks.marunthagam.modules.purchase.api.PurchaseHistory;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseLedgerSource;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseRates;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseInvoice;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseHistoryRepository;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface PurchaseHistoryMapper {

    PurchaseHistory.Totals toTotals(PurchaseHistoryRepository.TotalsRow row);

    PurchaseHistory.PurchaseInvoiceRow toSupplierInvoice(PurchaseHistoryRepository.InvoiceRow row);

    PurchaseHistory.RegisterRow toRegister(PurchaseHistoryRepository.InvoiceRow row);

    PurchaseHistory.PurchaseItemRow toSupplierItem(PurchaseHistoryRepository.ItemRow row);

    PurchaseHistory.ItemTotalRow toItemTotal(PurchaseHistoryRepository.ItemRow row);

    PurchaseHistory.SupplierTotalRow toSupplierTotal(PurchaseHistoryRepository.SupplierRow row);

    PurchaseRates.Bought toBought(PurchaseHistoryRepository.BoughtRow row);

    @Mapping(target = "branchId", source = "branch.id")
    @Mapping(target = "branchName", source = "branch.name")
    @Mapping(target = "amount", source = "grandTotal")
    PurchaseLedgerSource.LedgerInvoice toLedger(PurchaseInvoice invoice);

    @Mapping(target = "branchId", source = "branch.id")
    @Mapping(target = "supplierId", source = "supplier.id")
    @Mapping(target = "amount", source = "grandTotal")
    PurchaseLedgerSource.InvoiceRef toRef(PurchaseInvoice invoice);
}
