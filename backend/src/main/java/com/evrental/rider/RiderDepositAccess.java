package com.evrental.rider;

import com.evrental.common.NotFoundException;
import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Gives the deposit ledger an up-to-date rider row locked for the money transaction. */
@Component
public class RiderDepositAccess {

    private final RiderRepository riders;
    private final EntityManager entityManager;

    public RiderDepositAccess(RiderRepository riders, EntityManager entityManager) {
        this.riders = riders;
        this.entityManager = entityManager;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Rider lock(UUID riderId) {
        Rider rider = riders.findForDepositUpdate(riderId)
                .orElseThrow(() -> NotFoundException.of("Rider", riderId));
        entityManager.refresh(rider);
        return rider;
    }
}
