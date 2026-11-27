package com.store.service;

import com.store.dto.ProductResponse;
import com.store.entity.Product;
import com.store.enums.Unit;
import com.store.exception.ResourceNotFoundException;
import com.store.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class BarcodeServiceTest {

    @Autowired
    private ProductService productService;

    @Autowired
    private ProductRepository productRepository;

    private Product productWithBarcode;

    @BeforeEach
    void setUp() {
        productRepository.deleteAll();

        productWithBarcode = productRepository.save(Product.builder()
                .name("Green Milk")
                .sellingPrice(new BigDecimal("25.00"))
                .stockQuantity(new BigDecimal("50"))
                .unit(Unit.PACK)
                .barcode("8901234567890")
                .qrCode("QR-GREEN-MILK-001")
                .active(true)
                .build());
    }

    @Test
    void scanExistingBarcode() {
        ProductResponse result = productService.getByBarcode("8901234567890");

        assertNotNull(result);
        assertEquals("Green Milk", result.getName());
        assertEquals(0, new BigDecimal("25.00").compareTo(result.getSellingPrice()));
        assertEquals(0, new BigDecimal("50").compareTo(result.getStockQuantity()));
        assertEquals(Unit.PACK, result.getUnit());
    }

    @Test
    void scanExistingQrCode() {
        ProductResponse result = productService.getByQrCode("QR-GREEN-MILK-001");

        assertNotNull(result);
        assertEquals("Green Milk", result.getName());
    }

    @Test
    void handleUnknownBarcode() {
        assertThrows(ResourceNotFoundException.class,
                () -> productService.getByBarcode("0000000000000"));
    }

    @Test
    void handleUnknownQrCode() {
        assertThrows(ResourceNotFoundException.class,
                () -> productService.getByQrCode("QR-UNKNOWN-999"));
    }

    @Test
    void deactivatedProductNotFoundByBarcode() {
        productWithBarcode.setActive(false);
        productRepository.save(productWithBarcode);

        assertThrows(ResourceNotFoundException.class,
                () -> productService.getByBarcode("8901234567890"));
    }
}
