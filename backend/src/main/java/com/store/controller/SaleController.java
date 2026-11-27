package com.store.controller;

import com.store.dto.ApiResponse;
import com.store.dto.SaleRequest;
import com.store.dto.SaleResponse;
import com.store.service.SaleService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/sales")
public class SaleController {

    private final SaleService saleService;

    public SaleController(SaleService saleService) {
        this.saleService = saleService;
    }

    @PostMapping
    public ResponseEntity<ApiResponse<SaleResponse>> createSale(@Valid @RequestBody SaleRequest request) {
        SaleResponse sale = saleService.createSale(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Sale completed successfully", sale));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<Page<SaleResponse>>> getAllSales(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        Page<SaleResponse> sales;
        if (date != null) {
            sales = saleService.getSalesByDate(date, PageRequest.of(page, size));
        } else {
            sales = saleService.getAllSales(PageRequest.of(page, size));
        }
        return ResponseEntity.ok(ApiResponse.success(sales));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<SaleResponse>> getSale(@PathVariable Long id) {
        SaleResponse sale = saleService.getSale(id);
        return ResponseEntity.ok(ApiResponse.success(sale));
    }

    @GetMapping("/invoice/{invoiceNumber}")
    public ResponseEntity<ApiResponse<SaleResponse>> getSaleByInvoice(@PathVariable String invoiceNumber) {
        SaleResponse sale = saleService.getSaleByInvoice(invoiceNumber);
        return ResponseEntity.ok(ApiResponse.success(sale));
    }
}
