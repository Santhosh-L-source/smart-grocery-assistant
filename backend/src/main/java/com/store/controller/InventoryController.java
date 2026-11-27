package com.store.controller;

import com.store.dto.ApiResponse;
import com.store.dto.InventoryAdjustRequest;
import com.store.dto.ProductResponse;
import com.store.dto.StockMovementResponse;
import com.store.service.InventoryService;
import com.store.service.ProductService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/inventory")
public class InventoryController {

    private final InventoryService inventoryService;
    private final ProductService productService;

    public InventoryController(InventoryService inventoryService, ProductService productService) {
        this.inventoryService = inventoryService;
        this.productService = productService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<Page<ProductResponse>>> getInventory(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<ProductResponse> products = productService.getAllProducts(
                PageRequest.of(page, size, Sort.by("name")));
        return ResponseEntity.ok(ApiResponse.success(products));
    }

    @PostMapping("/adjust")
    public ResponseEntity<ApiResponse<ProductResponse>> adjustStock(
            @Valid @RequestBody InventoryAdjustRequest request) {
        ProductResponse product = inventoryService.adjustStock(request);
        return ResponseEntity.ok(ApiResponse.success("Stock adjusted successfully", product));
    }

    @GetMapping("/{productId}/movements")
    public ResponseEntity<ApiResponse<Page<StockMovementResponse>>> getMovements(
            @PathVariable Long productId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<StockMovementResponse> movements = inventoryService.getMovements(productId, PageRequest.of(page, size));
        return ResponseEntity.ok(ApiResponse.success(movements));
    }
}
