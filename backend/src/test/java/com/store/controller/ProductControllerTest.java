package com.store.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.store.config.JwtAuthenticationFilter;
import com.store.config.JwtUtil;
import com.store.dto.ProductRequest;
import com.store.dto.ProductResponse;
import com.store.enums.Unit;
import com.store.exception.ResourceNotFoundException;
import com.store.service.ProductService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ProductController.class)
@AutoConfigureMockMvc(addFilters = false)
class ProductControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private ProductService productService;

    @MockBean
    private JwtUtil jwtUtil;

    @MockBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @Test
    void createProduct_ValidBody_Returns201() throws Exception {
        ProductRequest request = ProductRequest.builder()
                .name("Green Milk")
                .sellingPrice(new BigDecimal("25.00"))
                .stockQuantity(new BigDecimal("50"))
                .unit(Unit.PIECE)
                .build();

        ProductResponse response = ProductResponse.builder()
                .id(1L)
                .name("Green Milk")
                .sellingPrice(new BigDecimal("25.00"))
                .stockQuantity(new BigDecimal("50"))
                .unit(Unit.PIECE)
                .active(true)
                .build();

        when(productService.createProduct(any())).thenReturn(response);

        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.name").value("Green Milk"))
                .andExpect(jsonPath("$.data.sellingPrice").value(25.00));
    }

    @Test
    void createProduct_MissingName_Returns400() throws Exception {
        ProductRequest request = ProductRequest.builder()
                .sellingPrice(new BigDecimal("25.00"))
                .stockQuantity(new BigDecimal("50"))
                .unit(Unit.PIECE)
                .build();

        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void getProduct_NonExistentId_Returns404() throws Exception {
        when(productService.getProduct(999L))
                .thenThrow(new ResourceNotFoundException("Product", "id", 999L));

        mockMvc.perform(get("/api/products/999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false));
    }
}
