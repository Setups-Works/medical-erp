package com.setupsworks.marunthagam.modules.payment.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.money.Decimals;
import com.setupsworks.marunthagam.modules.payment.api.ChequeStatusTotals;
import com.setupsworks.marunthagam.modules.payment.domain.ChequeLeaf.Status;
import com.setupsworks.marunthagam.modules.payment.repository.ChequeLeafRepository;
import com.setupsworks.marunthagam.modules.payment.repository.ChequeLeafRepository.StatusSum;
import com.setupsworks.marunthagam.modules.payment.repository.CustomerReceiptRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link ChequeStatusTotals} over the cheque register and the customer receipts made by cheque. */
@Service
class ChequeStatusTotalsService implements ChequeStatusTotals {

    private final ChequeLeafRepository leaves;
    private final CustomerReceiptRepository receipts;

    ChequeStatusTotalsService(ChequeLeafRepository leaves, CustomerReceiptRepository receipts) {
        this.leaves = leaves;
        this.receipts = receipts;
    }

    @Override
    @Transactional(readOnly = true)
    public Totals totals(UUID tenantId, LocalDate today) {
        List<StatusSum> written = leaves.sumByStatus(tenantId);
        BigDecimal outstanding = written.stream().filter(s -> s.getStatus() == Status.ISSUED).map(StatusSum::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        CustomerReceiptRepository.ChequeTotals received = receipts.sumCheques(tenantId, today);
        return new Totals(count(written, Status.ISSUED), outstanding, count(written, Status.CLEARED),
                count(written, Status.CANCELLED), received.getWaiting(), Decimals.orZero(received.getWaitingAmount()),
                received.getPostDated(), Decimals.orZero(received.getPostDatedAmount()), received.getCleared());
    }

    private static long count(List<StatusSum> sums, Status status) {
        return sums.stream().filter(s -> s.getStatus() == status).mapToLong(StatusSum::getLeaves).sum();
    }
}
