package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.party.api.TransporterDirectory;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallanRules;
import com.setupsworks.marunthagam.modules.sales.domain.InvoiceDispatch;
import com.setupsworks.marunthagam.modules.sales.domain.InvoiceDraft;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrderRules;

import org.springframework.stereotype.Component;

/** The rules for the order, transport and load of an invoice (WHS-16), the same while it is typed and after it is posted. */
@Component
class DispatchDetails {

    private final TransporterDirectory transporters;

    DispatchDetails(TransporterDirectory transporters) {
        this.transporters = transporters;
    }

    InvoiceDispatch.Details check(UUID tenantId, InvoiceDraft.Dispatch cmd, LocalDate docDate) {
        String orderNo = SalesOrderRules.clean(cmd.orderNo());
        if (orderNo != null && orderNo.length() > 40) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_DISPATCH_ORDER_NO_INVALID", "The order number can be at most 40 characters.").setProperty("field", "orderNo");
        }
        if (cmd.orderDate() != null && cmd.orderDate().isAfter(docDate)) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_DISPATCH_ORDER_DATE_INVALID", "The order date can't be after the invoice date.").setProperty("field", "orderDate");
        }
        if (cmd.orderDate() != null && orderNo == null) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_DISPATCH_ORDER_NO_INVALID", "Enter the order number as well, or leave the order date out.").setProperty("field", "orderNo");
        }
        String lr = DeliveryChallanRules.lrNo(cmd.lrNo());
        DeliveryChallanRules.checkLrDate(cmd.lrDate(), docDate);
        if (cmd.lrDate() != null && lr == null) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_CHALLAN_LR_INVALID", "Enter the L.R. number as well, or leave the L.R. date out.").setProperty("field", "lrNo");
        }
        String vehicle = DeliveryChallanRules.vehicle(cmd.vehicleNo());
        String transporterName = SalesOrderRules.clean(cmd.transporterName());
        if (cmd.transporterId() != null) {
            var t = transporters.find(tenantId, cmd.transporterId()).orElseThrow(() -> new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_DISPATCH_TRANSPORTER_INVALID",
                    "This transporter doesn't exist.").setProperty("field", "transporterId"));
            if (!t.active()) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_DISPATCH_TRANSPORTER_INVALID", t.name() + " is not active. Choose another transporter.").setProperty("field", "transporterId");
            }
            transporterName = t.name();
        } else if (transporterName != null && transporterName.length() > 200) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_DISPATCH_TRANSPORTER_INVALID", "The transporter name can be at most 200 characters.").setProperty("field", "transporterName");
        }
        if (cmd.cases() != null && (cmd.cases() < 1 || cmd.cases() > 100000)) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_DISPATCH_CASES_INVALID", "Enter the number of cases, 1 to 100000.").setProperty("field", "cases");
        }
        BigDecimal weight = null;
        if (cmd.weightKg() != null && !cmd.weightKg().isBlank()) {
            try {
                weight = new BigDecimal(cmd.weightKg().trim());
            } catch (NumberFormatException e) {
                weight = null;
            }
            if (weight == null || weight.signum() <= 0 || weight.scale() > 3 || weight.compareTo(new BigDecimal("999999.999")) > 0) {
                throw new MarunthagamException(ErrorKind.INVALID, "SALES_DISPATCH_WEIGHT_INVALID", "Enter the weight in kg, above 0 with up to 3 decimals.").setProperty("field", "weightKg");
            }
        }
        return new InvoiceDispatch.Details(orderNo, cmd.orderDate(), lr, cmd.lrDate(), cmd.transporterId(), transporterName, vehicle, cmd.cases(), weight);
    }
}
