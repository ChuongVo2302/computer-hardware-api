package com.example.hardwarestore.payment;

import com.example.hardwarestore.auth.AuthenticatedUser;
import com.example.hardwarestore.payment.dto.CreatePaymentRequest;
import com.example.hardwarestore.payment.dto.PaymentResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Starting and checking payments is for the logged-in customer (CUSTOMER role, see SecurityConfig).
 * The webhook is public: the provider has no JWT, so it proves who it is in its own way
 * (checked by the {@link com.example.hardwarestore.payment.provider.PaymentProvider}).
 */
@Tag(name = "Payments")
@RestController
@RequestMapping("/api/v1/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;

    @Operation(summary = "Start paying for my order",
            description = "The amount is the order total. Pay at the returned checkoutUrl; "
                    + "the provider then reports the outcome to the webhook.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentResponse createPayment(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                         @Valid @RequestBody CreatePaymentRequest request) {
        return paymentService.createPayment(currentUser.id(), request);
    }

    @Operation(summary = "Get the payment of my order")
    @GetMapping("/{orderCode}")
    public PaymentResponse getMyPayment(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                        @PathVariable String orderCode) {
        return paymentService.getMyPayment(currentUser.id(), orderCode);
    }

    @Operation(summary = "Payment provider callback",
            description = "Called by the payment provider, not by customers. With the mock provider, "
                    + "send the configured secret in X-Webhook-Secret and a status of SUCCEEDED or FAILED.")
    @SecurityRequirements // no JWT for this one
    @Parameter(in = ParameterIn.HEADER, name = "X-Webhook-Secret", description = "Mock provider only",
            schema = @Schema(type = "string"))
    @PostMapping(value = "/webhook", consumes = MediaType.APPLICATION_JSON_VALUE)
    public PaymentResponse webhook(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(examples = @ExampleObject(
                    value = "{\"transactionId\": \"MOCK-...\", \"status\": \"SUCCEEDED\"}")))
            @RequestBody String payload,
            @RequestHeader HttpHeaders headers) {
        return paymentService.handleWebhook(payload, headers);
    }
}
