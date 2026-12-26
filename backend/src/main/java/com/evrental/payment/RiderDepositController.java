package com.evrental.payment;

import com.evrental.auth.JwtPrincipal;
import com.evrental.rider.RiderService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/riders/{riderCode}/deposit")
@PreAuthorize("hasAnyRole('SUPER_ADMIN','FLEET_ADMIN')")
public class RiderDepositController {

    private final DepositLedger deposits;
    private final RiderService riders;

    public RiderDepositController(DepositLedger deposits, RiderService riders) {
        this.deposits = deposits;
        this.riders = riders;
    }

    @PostMapping("/top-ups")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void topUp(@PathVariable String riderCode, @Valid @RequestBody TopUp request,
                      @AuthenticationPrincipal JwtPrincipal principal) {
        deposits.topUp(riders.findByRiderCode(riderCode).getId(), request.reference(),
                request.amount().longValueExact(), principal.userId());
    }

    public record TopUp(
            @NotNull @Positive(message = "Enter a top-up greater than zero")
            @Digits(integer = 15, fraction = 0) BigDecimal amount,
            @NotNull UUID reference) {}
}
