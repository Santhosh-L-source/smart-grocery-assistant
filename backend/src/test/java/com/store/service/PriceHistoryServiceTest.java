package com.store.service;

import com.store.dto.PriceHistoryResponse;
import com.store.dto.PriceUpdateRequest;
import com.store.dto.ProductResponse;
import com.store.entity.Product;
import com.store.enums.Unit;
import com.store.repository.PriceHistoryRepository;
import com.store.repository.ProductRepository;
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
class PriceHistoryServiceTest {

    @Autowired
    private PriceHistoryService priceHistoryService;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private PriceHistoryRepository priceHistoryRepository;

    private Product egg;

    @BeforeEach
    void setUp() {
        priceHistoryRepository.deleteAll();
        productRepository.deleteAll();

        egg = productRepository.save(Product.builder()
                .name("Egg")
                .sellingPrice(new BigDecimal("6.00"))
                .stockQuantity(new BigDecimal("100"))
                .unit(Unit.PIECE)
                .active(true)
                .build());
    }

    @Test
    void updateProductPrice() {
        PriceUpdateRequest request = new PriceUpdateRequest();
        request.setNewPrice(new BigDecimal("7.00"));

        ProductResponse updated = priceHistoryService.updatePrice(egg.getId(), request, "admin");

        assertEquals(0, new BigDecimal("7.00").compareTo(updated.getSellingPrice()));
    }

    @Test
    void savePriceHistoryCorrectly() {
        PriceUpdateRequest request = new PriceUpdateRequest();
        request.setNewPrice(new BigDecimal("7.00"));

        priceHistoryService.updatePrice(egg.getId(), request, "admin");

        Page<PriceHistoryResponse> history = priceHistoryService.getProductPriceHistory(
                egg.getId(), PageRequest.of(0, 10));

        assertEquals(1, history.getTotalElements());
        PriceHistoryResponse entry = history.getContent().get(0);
        assertEquals(0, new BigDecimal("6.00").compareTo(entry.getOldPrice()));
        assertEquals(0, new BigDecimal("7.00").compareTo(entry.getNewPrice()));
        assertEquals("admin", entry.getUpdatedBy());
        assertEquals("Egg", entry.getProductName());
    }

    @Test
    void multiplePriceUpdatesCreateMultipleHistoryEntries() {
        PriceUpdateRequest req1 = new PriceUpdateRequest();
        req1.setNewPrice(new BigDecimal("7.00"));
        priceHistoryService.updatePrice(egg.getId(), req1, "admin");

        PriceUpdateRequest req2 = new PriceUpdateRequest();
        req2.setNewPrice(new BigDecimal("8.00"));
        priceHistoryService.updatePrice(egg.getId(), req2, "admin");

        Page<PriceHistoryResponse> history = priceHistoryService.getProductPriceHistory(
                egg.getId(), PageRequest.of(0, 10));

        assertEquals(2, history.getTotalElements());
    }
}
