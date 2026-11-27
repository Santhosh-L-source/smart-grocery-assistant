package com.store.service;

import com.store.dto.InventoryAdjustRequest;
import com.store.dto.ProductResponse;
import com.store.dto.StockMovementResponse;
import com.store.entity.Product;
import com.store.enums.MovementType;
import com.store.enums.Unit;
import com.store.exception.InsufficientStockException;
import com.store.repository.PriceHistoryRepository;
import com.store.repository.ProductRepository;
import com.store.repository.SaleRepository;
import com.store.repository.StockMovementRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class InventoryServiceTest {

    @Autowired
    private InventoryService inventoryService;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private StockMovementRepository stockMovementRepository;

    @Autowired
    private SaleRepository saleRepository;

    @Autowired
    private PriceHistoryRepository priceHistoryRepository;

    private Product rice;

    @BeforeEach
    void setUp() {
        priceHistoryRepository.deleteAll();
        stockMovementRepository.deleteAll();
        saleRepository.deleteAll();
        productRepository.deleteAll();

        rice = productRepository.save(Product.builder()
                .name("Rice")
                .sellingPrice(new BigDecimal("65.00"))
                .stockQuantity(new BigDecimal("50"))
                .unit(Unit.KG)
                .active(true)
                .build());
    }

    @Test
    void addStockViaPurchase() {
        InventoryAdjustRequest request = InventoryAdjustRequest.builder()
                .productId(rice.getId())
                .quantity(new BigDecimal("20"))
                .movementType(MovementType.PURCHASE)
                .notes("Weekly restock")
                .build();

        ProductResponse result = inventoryService.adjustStock(request);

        assertEquals(0, new BigDecimal("70").compareTo(result.getStockQuantity()));
    }

    @Test
    void addStockViaReturn() {
        InventoryAdjustRequest request = InventoryAdjustRequest.builder()
                .productId(rice.getId())
                .quantity(new BigDecimal("5"))
                .movementType(MovementType.RETURN)
                .notes("Customer return")
                .build();

        ProductResponse result = inventoryService.adjustStock(request);

        assertEquals(0, new BigDecimal("55").compareTo(result.getStockQuantity()));
    }

    @Test
    void setStockViaAdjustment() {
        InventoryAdjustRequest request = InventoryAdjustRequest.builder()
                .productId(rice.getId())
                .quantity(new BigDecimal("30"))
                .movementType(MovementType.ADJUSTMENT)
                .notes("Physical count correction")
                .build();

        ProductResponse result = inventoryService.adjustStock(request);

        assertEquals(0, new BigDecimal("30").compareTo(result.getStockQuantity()));
    }

    @Test
    void preventNegativeStockOnAdjustment() {
        InventoryAdjustRequest request = InventoryAdjustRequest.builder()
                .productId(rice.getId())
                .quantity(new BigDecimal("-10"))
                .movementType(MovementType.ADJUSTMENT)
                .build();

        assertThrows(InsufficientStockException.class, () -> inventoryService.adjustStock(request));

        Product unchanged = productRepository.findById(rice.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("50").compareTo(unchanged.getStockQuantity()));
    }

    @Test
    void rejectSaleMovementTypeThroughInventoryAdjust() {
        InventoryAdjustRequest request = InventoryAdjustRequest.builder()
                .productId(rice.getId())
                .quantity(new BigDecimal("5"))
                .movementType(MovementType.SALE)
                .build();

        assertThrows(IllegalArgumentException.class, () -> inventoryService.adjustStock(request));
    }

    @Test
    void recordStockMovementHistory() {
        InventoryAdjustRequest request = InventoryAdjustRequest.builder()
                .productId(rice.getId())
                .quantity(new BigDecimal("20"))
                .movementType(MovementType.PURCHASE)
                .notes("Bulk order")
                .build();

        inventoryService.adjustStock(request);

        Page<StockMovementResponse> movements = inventoryService.getMovements(
                rice.getId(), PageRequest.of(0, 10));

        assertEquals(1, movements.getTotalElements());
        StockMovementResponse movement = movements.getContent().get(0);
        assertEquals(MovementType.PURCHASE, movement.getMovementType());
        assertEquals(0, new BigDecimal("20").compareTo(movement.getQuantity()));
        assertEquals("Bulk order", movement.getNotes());
    }
}
