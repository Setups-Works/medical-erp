package com.setupsworks.marunthagam.modules.taxation.service;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.taxation.domain.Inward;
import com.setupsworks.marunthagam.modules.taxation.domain.ItcBlock;
import com.setupsworks.marunthagam.modules.taxation.dto.request.ItcBlockRequest;
import com.setupsworks.marunthagam.modules.taxation.dto.response.ItcRegisterResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.ItcRowResponse;
import com.setupsworks.marunthagam.modules.taxation.repository.ItcBlockRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** GST-10: the input tax credit register from posted purchases, with the credit the user says not to take. */
@Service
public class ItcService {

    record Totals(TaxSum available, TaxSum blocked) {
    }

    private record Document(Inward head, TaxSum sum) {
    }

    private final GstReturnReader queries;
    private final GstPeriods periods;
    private final ItcBlockRepository blocks;
    private final AuditRecorder audit;

    ItcService(GstReturnReader queries, GstPeriods periods, ItcBlockRepository blocks,
            AuditRecorder audit) {
        this.queries = queries;
        this.periods = periods;
        this.blocks = blocks;
        this.audit = audit;
    }

    /** One entry per purchase or note; a note's amounts are negative. */
    private List<Document> documents(UUID tenantId, UUID companyId, YearMonth month) {
        Map<String, Document> out = new LinkedHashMap<>();
        for (Inward l : queries.inward(tenantId, companyId, month.atDay(1), month.atEndOfMonth())) {
            String key = l.note() + "|" + l.invoiceNo() + "|" + l.invoiceId();
            Document d = out.get(key);
            boolean first = d == null;
            if (first) {
                d = new Document(l, new TaxSum());
                out.put(key, d);
            }
            d.sum().add(l.note() ? -1 : 1, l.taxable(), l.igst(), l.cgst(), l.sgst(), first ? l.cess() : null);
        }
        return new ArrayList<>(out.values());
    }

    private Map<UUID, String> blocks(UUID tenantId) {
        return blocks.findByTenantId(tenantId).stream()
                .collect(Collectors.toMap(ItcBlock::getPurchaseInvoiceId, ItcBlock::getReason));
    }

    /** Credit needs a registered supplier; a blocked purchase (and its returns) is taken out. */
    private static String why(Document d, Map<UUID, String> blocks) {
        if (!d.head().inputCredit()) {
            return "No input tax credit: composition or unregistered company";
        }
        if (d.head().gstin() == null || d.head().gstin().isBlank()) {
            return "Supplier has no GSTIN";
        }
        return d.head().invoiceId() == null ? null : blocks.get(d.head().invoiceId());
    }

    Totals totals(UUID tenantId, UUID companyId, YearMonth month) {
        Map<UUID, String> blocks = blocks(tenantId);
        TaxSum available = new TaxSum();
        TaxSum blocked = new TaxSum();
        for (Document d : documents(tenantId, companyId, month)) {
            TaxSum s = d.sum();
            available.add(1, s.taxable, s.igst, s.cgst, s.sgst, s.cess);
            if (why(d, blocks) != null) {
                blocked.add(1, s.taxable, s.igst, s.cgst, s.sgst, s.cess);
            }
        }
        return new Totals(available, blocked);
    }

    @Transactional(readOnly = true)
    public ItcRegisterResponse register(String period, UUID companyId) {
        return read(TenantContext.requireTenantId(), period, periods.company(companyId).id());
    }

    private ItcRegisterResponse read(UUID tenantId, String period, UUID companyId) {
        YearMonth month = GstPeriods.month(period);
        Map<UUID, String> blocks = blocks(tenantId);
        List<ItcRowResponse> rows = documents(tenantId, companyId, month).stream().map(d -> {
            String reason = why(d, blocks);
            Inward h = d.head();
            return new ItcRowResponse(h.invoiceId(), h.note(), h.invoiceNo(), h.date(), h.gstin(), h.supplier(),
                    TaxSum.money(d.sum().taxable), TaxSum.money(d.sum().tax()), reason == null, reason);
        }).toList();
        Totals t = totals(tenantId, companyId, month);
        return new ItcRegisterResponse(period, periods.options(), companyId, rows,
                TaxSum.money(t.available().tax().subtract(t.blocked().tax())), TaxSum.money(t.blocked().tax()));
    }

    /** A blank reason gives the credit back. */
    @Transactional
    public ItcRegisterResponse block(String period, UUID companyId, ItcBlockRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        if (blocks.countPurchases(tenantId, in.invoiceId()) == 0) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "TAXATION_PURCHASE_NOT_FOUND",
                    "We couldn’t find that purchase.");
        }
        if (in.reason() == null || in.reason().isBlank()) {
            blocks.remove(tenantId, in.invoiceId());
        } else {
            blocks.put(tenantId, in.invoiceId(), in.reason().strip(), TenantContext.userId().orElseThrow());
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.GST_RETURN, in.invoiceId(),
                "Changed whether input tax credit is taken on a purchase"));
        return read(tenantId, period, periods.company(companyId).id());
    }
}
