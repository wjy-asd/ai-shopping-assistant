package com.example.aixiaogou.controller;

import com.example.aixiaogou.common.CurrentUserContext;
import com.example.aixiaogou.common.Result;
import com.example.aixiaogou.dto.PaymentConfirmationRequest;
import com.example.aixiaogou.dto.PaymentCallbackRequest;
import com.example.aixiaogou.dto.PaymentRequest;
import com.example.aixiaogou.dto.PaymentResult;
import com.example.aixiaogou.service.PaymentService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/payment")
public class PaymentController {
    private final PaymentService paymentService;
    public PaymentController(PaymentService paymentService) { this.paymentService = paymentService; }

    @PostMapping("/order/{orderNo}")
    public Result<PaymentResult> create(@PathVariable String orderNo, @RequestBody PaymentRequest request) {
        return Result.ok(paymentService.create(orderNo, CurrentUserContext.requireUserId(), request.amount()));
    }

    @GetMapping("/{paymentNo}")
    public Result<PaymentResult> get(@PathVariable String paymentNo) {
        return Result.ok(paymentService.get(paymentNo, CurrentUserContext.requireUserId()));
    }

    @PostMapping("/{paymentNo}/confirm")
    public Result<PaymentResult> confirm(@PathVariable String paymentNo,
                                         @RequestBody PaymentConfirmationRequest request) {
        return Result.ok(paymentService.confirm(paymentNo, CurrentUserContext.requireUserId(),
                request.amount(), Boolean.TRUE.equals(request.confirmed())));
    }

    @PostMapping("/{paymentNo}/callback")
    public Result<PaymentResult> callback(@PathVariable String paymentNo,
                                          @RequestBody PaymentCallbackRequest request) {
        return Result.ok(paymentService.callback(paymentNo, CurrentUserContext.requireUserId(),
                request.amount(), Boolean.TRUE.equals(request.success())));
    }
}
