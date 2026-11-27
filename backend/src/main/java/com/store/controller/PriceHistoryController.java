package com.store.controller;

import com.store.dto.ApiResponse;
import com.store.dto.PriceHistoryResponse;
import com.store.dto.PriceUpdateRequest;
import com.store.dto.ProductResponse;
import com.store.service.PriceHistoryService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/products")
public class PriceHistoryController {

    private final PriceHistoryService priceHistoryService;

    public PriceHistoryController(PriceHistoryService priceHistoryService) {
        this.priceHistoryService = priceHistoryService;
    }

    @PostMapping("/{id}/price-update")
    public ResponseEntity<ApiResponse<ProductResponse>> updatePrice(
            @PathVariable Long id,
            @Valid @RequestBody PriceUpdateRequest request,
            Authentication authentication) {
        String username = authentication != null ? authentication.getName() : "system";
        ProductResponse product = priceHistoryService.updatePrice(id, request, username);
        return ResponseEntity.ok(ApiResponse.success("Price updated successfully", product));
    }

    @GetMapping("/{id}/price-history")
    public ResponseEntity<ApiResponse<Page<PriceHistoryResponse>>> getProductPriceHistory(
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<PriceHistoryResponse> history = priceHistoryService.getProductPriceHistory(id, PageRequest.of(page, size));
        return ResponseEntity.ok(ApiResponse.success(history));
    }

    @GetMapping("/price-history")
    public ResponseEntity<ApiResponse<Page<PriceHistoryResponse>>> getAllPriceHistory(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<PriceHistoryResponse> history = priceHistoryService.getAllPriceHistory(PageRequest.of(page, size));
        return ResponseEntity.ok(ApiResponse.success(history));
    }
}
