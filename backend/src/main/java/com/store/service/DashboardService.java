package com.store.service;

import com.store.cache.StoreCacheService;
import com.store.dto.DailySalesResponse;
import com.store.dto.ProductWiseSalesResponse;
import com.store.enums.SaleStatus;
import com.store.repository.SaleItemRepository;
import com.store.repository.SaleRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class DashboardService {

    private final SaleRepository saleRepository;
    private final SaleItemRepository saleItemRepository;
    private final StoreCacheService cacheService;
    private final long dashboardTtlSeconds;

    public DashboardService(SaleRepository saleRepository, SaleItemRepository saleItemRepository) {
        this(saleRepository, saleItemRepository, null, 30L);
    }

    @Autowired
    public DashboardService(
            SaleRepository saleRepository,
            SaleItemRepository saleItemRepository,
            StoreCacheService cacheService,
            @Value("${store.cache.ttl.dashboard-summary-seconds:30}") long dashboardTtlSeconds) {
        this.saleRepository = saleRepository;
        this.saleItemRepository = saleItemRepository;
        this.cacheService = cacheService;
        this.dashboardTtlSeconds = dashboardTtlSeconds;
    }

    @Transactional(readOnly = true)
    public DailySalesResponse getDailySales(LocalDate date) {
        String cacheKey = "dashboard-summary:" + date.toString();
        if (cacheService != null && cacheService.isEnabled()) {
            DailySalesResponse cached = cacheService.get(cacheKey, DailySalesResponse.class);
            if (cached != null) {
                return cached;
            }
        }

        LocalDateTime start = date.atStartOfDay();
        LocalDateTime end = date.plusDays(1).atStartOfDay();

        BigDecimal total = saleRepository.sumFinalAmountByStatusAndDateRange(
                SaleStatus.COMPLETED, start, end);

        long count = saleRepository.findByStatusAndDateRange(SaleStatus.COMPLETED, start, end).size();

        DailySalesResponse response = DailySalesResponse.builder()
                .date(date)
                .totalSales(total != null ? total : BigDecimal.ZERO)
                .transactionCount(count)
                .build();

        if (cacheService != null && cacheService.isEnabled()) {
            cacheService.put(cacheKey, response, dashboardTtlSeconds);
        }

        return response;
    }

    @Transactional(readOnly = true)
    public List<ProductWiseSalesResponse> getProductWiseSales(LocalDate date) {
        LocalDateTime start = date.atStartOfDay();
        LocalDateTime end = date.plusDays(1).atStartOfDay();

        List<Object[]> rows = saleItemRepository.findProductWiseSales(start, end);
        List<ProductWiseSalesResponse> result = new java.util.ArrayList<ProductWiseSalesResponse>();
        for (Object[] row : rows) {
            result.add(ProductWiseSalesResponse.builder()
                    .productName((String) row[0])
                    .unit((String) row[1])
                    .totalQuantity((BigDecimal) row[2])
                    .build());
        }
        return result;
    }
}
