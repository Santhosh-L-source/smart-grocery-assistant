package com.store.service;

import com.store.dto.DailySalesResponse;
import com.store.dto.ProductWiseSalesResponse;
import com.store.enums.SaleStatus;
import com.store.repository.SaleItemRepository;
import com.store.repository.SaleRepository;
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

    public DashboardService(SaleRepository saleRepository, SaleItemRepository saleItemRepository) {
        this.saleRepository = saleRepository;
        this.saleItemRepository = saleItemRepository;
    }

    @Transactional(readOnly = true)
    public DailySalesResponse getDailySales(LocalDate date) {
        LocalDateTime start = date.atStartOfDay();
        LocalDateTime end = date.plusDays(1).atStartOfDay();

        BigDecimal total = saleRepository.sumFinalAmountByStatusAndDateRange(
                SaleStatus.COMPLETED, start, end);

        long count = saleRepository.findByStatusAndDateRange(SaleStatus.COMPLETED, start, end).size();

        return DailySalesResponse.builder()
                .date(date)
                .totalSales(total != null ? total : BigDecimal.ZERO)
                .transactionCount(count)
                .build();
    }

    @Transactional(readOnly = true)
    public List<ProductWiseSalesResponse> getProductWiseSales(LocalDate date) {
        LocalDateTime start = date.atStartOfDay();
        LocalDateTime end = date.plusDays(1).atStartOfDay();

        List<Object[]> rows = saleItemRepository.findProductWiseSales(start, end);
        List<ProductWiseSalesResponse> result = new java.util.ArrayList<>();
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
