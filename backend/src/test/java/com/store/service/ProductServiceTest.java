package com.store.service;

import com.store.dto.ProductRequest;
import com.store.dto.ProductResponse;
import com.store.entity.Product;
import com.store.enums.Unit;
import com.store.exception.DuplicateResourceException;
import com.store.exception.ResourceNotFoundException;
import com.store.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private ProductService productService;

    private ProductRequest validRequest;
    private Product savedProduct;

    @BeforeEach
    void setUp() {
        validRequest = ProductRequest.builder()
                .name("Eggs")
                .brand("Farm Fresh")
                .category("Dairy")
                .sellingPrice(new BigDecimal("6.00"))
                .stockQuantity(new BigDecimal("100"))
                .unit(Unit.PIECE)
                .barcode("123456789")
                .build();

        savedProduct = Product.builder()
                .id(1L)
                .name("Eggs")
                .brand("Farm Fresh")
                .category("Dairy")
                .sellingPrice(new BigDecimal("6.00"))
                .stockQuantity(new BigDecimal("100"))
                .unit(Unit.PIECE)
                .barcode("123456789")
                .active(true)
                .build();
    }

    @Test
    void createProduct_Success() {
        when(productRepository.existsByBarcodeAndActiveTrue("123456789")).thenReturn(false);
        when(productRepository.save(any(Product.class))).thenReturn(savedProduct);

        ProductResponse response = productService.createProduct(validRequest);

        assertThat(response.getName()).isEqualTo("Eggs");
        assertThat(response.getSellingPrice()).isEqualByComparingTo(new BigDecimal("6.00"));
        assertThat(response.getUnit()).isEqualTo(Unit.PIECE);
        verify(productRepository).save(any(Product.class));
    }

    @Test
    void createProduct_DuplicateBarcode_ThrowsException() {
        when(productRepository.existsByBarcodeAndActiveTrue("123456789")).thenReturn(true);

        assertThatThrownBy(() -> productService.createProduct(validRequest))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("123456789");
    }

    @Test
    void updateProduct_Success() {
        ProductRequest updateRequest = ProductRequest.builder()
                .name("Eggs Premium")
                .brand("Farm Fresh")
                .category("Dairy")
                .sellingPrice(new BigDecimal("7.00"))
                .stockQuantity(new BigDecimal("100"))
                .unit(Unit.PIECE)
                .barcode("123456789")
                .build();

        when(productRepository.findByIdAndActiveTrue(1L)).thenReturn(Optional.of(savedProduct));
        when(productRepository.existsByBarcodeAndIdNotAndActiveTrue("123456789", 1L)).thenReturn(false);
        when(productRepository.save(any(Product.class))).thenReturn(savedProduct);

        ProductResponse response = productService.updateProduct(1L, updateRequest);

        assertThat(response).isNotNull();
        verify(productRepository).save(any(Product.class));
    }

    @Test
    void getProduct_NotFound_ThrowsException() {
        when(productRepository.findByIdAndActiveTrue(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.getProduct(999L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Product");
    }

    @Test
    void deactivateProduct_SetsActiveFalse() {
        when(productRepository.findByIdAndActiveTrue(1L)).thenReturn(Optional.of(savedProduct));
        when(productRepository.save(any(Product.class))).thenReturn(savedProduct);

        productService.deactivateProduct(1L);

        assertThat(savedProduct.isActive()).isFalse();
        verify(productRepository).save(savedProduct);
    }

    @Test
    void searchProducts_ReturnsMatchingResults() {
        PageRequest pageable = PageRequest.of(0, 20);
        Page<Product> page = new PageImpl<>(List.of(savedProduct));
        when(productRepository.search(eq("Egg"), eq(pageable))).thenReturn(page);

        Page<ProductResponse> result = productService.searchProducts("Egg", pageable);

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().get(0).getName()).isEqualTo("Eggs");
    }
}
