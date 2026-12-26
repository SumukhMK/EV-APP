package com.evrental.payment;

import com.evrental.service.ServiceJobClosedEvent;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Deposit deductions commit with the workshop decision. Other repair charges
 * follow committed closes asynchronously and are guarded by the job's unique charge key.
 */
@Component
public class ServiceJobClosedListener {

    private final RiderChargeService charges;

    public ServiceJobClosedListener(RiderChargeService charges) {
        this.charges = charges;
    }

    @org.springframework.context.event.EventListener(condition = "#a0.liability().name() == 'DEPOSIT'")
    public void onDepositRepairClosed(ServiceJobClosedEvent event) {
        charges.recordDepositCharge(event);
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT,
            condition = "#a0.liability().name() != 'DEPOSIT'")
    public void onServiceJobClosed(ServiceJobClosedEvent event) {
        charges.raiseFor(event);
    }
}
