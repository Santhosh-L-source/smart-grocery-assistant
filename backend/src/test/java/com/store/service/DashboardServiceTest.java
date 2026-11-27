package com.store.service;

import com.store.dto.*;
import com.store.entity.Product;
import com.store.enums.Unit;
import com.store.repository.ProductRepository;
import com.store.repository.SaleRepository;
import com.store.repository.StockMovementRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class DashboardServiceTest {

    @Autowired
    private DashboardService dashboardService;

    @Autowired
    private SaleService saleService;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private SaleRepository saleRepository;

    @Autowired
    private StockMovementRepository stockMovementRepository;

    private Product egg;
    private Product milk;

    @BeforeEach
    void setUp() {
        stockMovementRepository.deleteAll();
        saleRepository.deleteAll();
        productRepository.deleteAll();

        egg = productRepository.save(Product.builder()
                .name("Egg")
                .sellingPrice(new BigDecimal("6.00"))
                .stockQuantity(new BigDecimal("1000"))
                .unit(Unit.PIECE)
                .active(true)
                .build());

        milk = productRepository.save(Product.builder()
                .name("Green Milk")
                .sellingPrice(new BigDecimal("25.00"))
                .stockQuantity(new BigDecimal("500"))
                .unit(Unit.PACK)
                .active(true)
                .build());
    }

    @Test
    void calculateDailyTotalSalesCorrectly() {
        saleService.createSale(SaleRequest.builder()
                .items(List.of(SaleItemRequest.builder().productId(egg.getId()).quantity(new BigDecimal("10")).build()))
                .build());

        saleService.createSale(SaleRequest.builder()
                .items(List.of(SaleItemRequest.builder().productId(milk.getId()).quantity(new BigDecimal("2")).build()))
                .build());

        DailySalesResponse daily = dashboardService.getDailySales(LocalDate.now());

        assertEquals(0, new BigDecimal("110.00").compareTo(daily.getTotalSales()));
        assertEquals(2, daily.getTransactionCount());
    }

    @Test
    void calculateProductWiseQuantitiesCorrectly() {
        saleService.createSale(SaleRequest.builder()
                .items(List.of(
                        SaleItemRequest.builder().productId(egg.getId()).quantity(new BigDecimal("10")).build(),
                        SaleItemRequest.builder().productId(milk.getId()).quantity(new BigDecimal("2")).build()
                ))
                .build());

        saleService.createSale(SaleRequest.builder()
                .items(List.of(
                        SaleItemRequest.builder().productId(egg.getId()).quantity(new BigDecimal("5")).build()
                ))
                .build());

        List<ProductWiseSalesResponse> productWise = dashboardService.getProductWiseSales(LocalDate.now());

        assertEquals(2, productWise.size());

        ProductWiseSalesResponse eggSales = productWise.stream()
                .filter(p -> p.getProductName().equals("Egg"))
                .findFirst().orElseThrow();
        assertEquals(0, new BigDecimal("15").compareTo(eggSales.getTotalQuantity()));

        ProductWiseSalesResponse milkSales = productWise.stream()
                .filter(p -> p.getProductName().equals("Green Milk"))
                .findFirst().orElseThrow();
        assertEquals(0, new BigDecimal("2").compareTo(milkSales.getTotalQuantity()));
    }

    @Test
    void emptyDashboardForDateWithNoSales() {
        DailySalesResponse daily = dashboardService.getDailySales(LocalDate.of(2020, 1, 1));

        assertEquals(0, BigDecimal.ZERO.compareTo(daily.getTotalSales()));
        assertEquals(0, daily.getTransactionCount());
    }

    @Test
    void testPhase6DashboardScenario_GreenMilk24_BlueMilk22_Eggs50() {
        Product blueMilk = productRepository.save(Product.builder()
                .name("Blue Milk")
                .sellingPrice(new BigDecimal("22.00"))
                .stockQuantity(new BigDecimal("100"))
                .unit(Unit.PACK)
                .active(true)
                .build());

        // Sale: Green Milk (24 @ 25 = 600) + Blue Milk (22 @ 22 = 484) + Eggs (50 @ 6 = 300)
        // Total expected = 600 + 484 + 300 = 1384
        saleService.createSale(SaleRequest.builder()
                .items(List.of(
                        SaleItemRequest.builder().productId(milk.getId()).quantity(new BigDecimal("24")).build(),
                        SaleItemRequest.builder().productId(blueMilk.getId()).quantity(new BigDecimal("22")).build(),
                        SaleItemRequest.builder().productId(egg.getId()).quantity(new BigDecimal("50")).build()
                ))
                .build());

        LocalDate today = LocalDate.now();
        DailySalesResponse daily = dashboardService.getDailySales(today);
        assertEquals(0, new BigDecimal("1384.00").compareTo(daily.getTotalSales()));
        assertEquals(1, daily.getTransactionCount());

        List<ProductWiseSalesResponse> productWise = dashboardService.getProductWiseSales(today);
        assertEquals(3, productWise.size());

        var greenMilkSale = productWise.stream().filter(p -> p.getProductName().equals("Green Milk")).findFirst().orElseThrow();
        assertEquals(0, new BigDecimal("24").compareTo(greenMilkSale.getTotalQuantity()));

        var blueMilkSale = productWise.stream().filter(p -> p.getProductName().equals("Blue Milk")).findFirst().orElseThrow();
        assertEquals(0, new BigDecimal("22").compareTo(blueMilkSale.getTotalQuantity()));

        var eggSale = productWise.stream().filter(p -> p.getProductName().equals("Egg")).findFirst().orElseThrow();
        assertEquals(0, new BigDecimal("50").compareTo(eggSale.getTotalQuantity()));

        // Date filtering: Yesterday should have 0 sales
        LocalDate yesterday = today.minusDays(1);
        DailySalesResponse yesterdayDaily = dashboardService.getDailySales(yesterday);
        assertEquals(0, BigDecimal.ZERO.compareTo(yesterdayDaily.getTotalSales()));
        assertEquals(0, yesterdayDaily.getTransactionCount());
        assertTrue(dashboardService.getProductWiseSales(yesterday).isEmpty());
    }
}
