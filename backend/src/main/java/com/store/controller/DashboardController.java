package com.store.controller;

import com.store.dto.ApiResponse;
import com.store.dto.DailySalesResponse;
import com.store.dto.ProductWiseSalesResponse;
import com.store.service.DashboardService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/daily-sales")
    public ResponseEntity<ApiResponse<DailySalesResponse>> getDailySales(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        DailySalesResponse response = dashboardService.getDailySales(date);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @GetMapping("/product-wise-sales")
    public ResponseEntity<ApiResponse<List<ProductWiseSalesResponse>>> getProductWiseSales(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        List<ProductWiseSalesResponse> response = dashboardService.getProductWiseSales(date);
        return ResponseEntity.ok(ApiResponse.success(response));
    }
}
