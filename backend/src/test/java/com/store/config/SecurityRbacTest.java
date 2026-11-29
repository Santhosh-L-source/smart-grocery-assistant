package com.store.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.store.dto.InventoryAdjustRequest;
import com.store.dto.PriceUpdateRequest;
import com.store.dto.ProductRequest;
import com.store.dto.VoiceConfirmRequest;
import com.store.entity.Product;
import com.store.enums.MovementType;
import com.store.enums.Unit;
import com.store.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.groq.api-key=")
@AutoConfigureMockMvc
@Transactional
class SecurityRbacTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ProductRepository productRepository;

    private Long testProductId;

    @BeforeEach
    void setUp() {
        Product product = Product.builder()
                .name("Rbac Test Product")
                .sellingPrice(new BigDecimal("10.00"))
                .stockQuantity(new BigDecimal("100"))
                .unit(Unit.PIECE)
                .active(true)
                .build();
        Product saved = productRepository.save(product);
        testProductId = saved.getId();
    }

    // ----------------------------------------------------
    // Unauthenticated Requests -> 401 Unauthorized
    // ----------------------------------------------------

    @Test
    void unauthenticated_POST_Products_Returns401() throws Exception {
        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unauthenticated_GET_Products_Returns401() throws Exception {
        mockMvc.perform(get("/api/products"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unauthenticated_AdjustInventory_Returns401() throws Exception {
        mockMvc.perform(post("/api/inventory/adjust")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unauthenticated_PriceUpdate_Returns401() throws Exception {
        mockMvc.perform(post("/api/products/" + testProductId + "/price-update")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unauthenticated_VoiceConfirmPriceUpdate_Returns401() throws Exception {
        mockMvc.perform(post("/api/voice/confirm-price-update")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unauthenticated_Dashboard_Returns401() throws Exception {
        mockMvc.perform(get("/api/dashboard/daily-sales?date=2026-11-26"))
                .andExpect(status().isUnauthorized());
    }

    // ----------------------------------------------------
    // STAFF Role -> 403 Forbidden on Admin APIs
    // ----------------------------------------------------

    @Test
    @WithMockUser(username = "5780", roles = {"STAFF"})
    void staff_POST_Products_Returns403() throws Exception {
        ProductRequest req = ProductRequest.builder()
                .name("Staff Product")
                .sellingPrice(new BigDecimal("5.00"))
                .unit(Unit.PIECE)
                .build();

        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "1509", roles = {"STAFF"})
    void staff_PUT_Products_Returns403() throws Exception {
        ProductRequest req = ProductRequest.builder()
                .name("Staff Updated Product")
                .sellingPrice(new BigDecimal("6.00"))
                .unit(Unit.PIECE)
                .build();

        mockMvc.perform(put("/api/products/" + testProductId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "1509", roles = {"STAFF"})
    void staff_DELETE_Products_Returns403() throws Exception {
        mockMvc.perform(delete("/api/products/" + testProductId))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "1509", roles = {"STAFF"})
    void staff_AdjustInventory_Returns403() throws Exception {
        InventoryAdjustRequest req = new InventoryAdjustRequest();
        req.setProductId(testProductId);
        req.setQuantity(new BigDecimal("10"));
        req.setMovementType(MovementType.PURCHASE);

        mockMvc.perform(post("/api/inventory/adjust")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "1509", roles = {"STAFF"})
    void staff_PriceUpdate_Returns403() throws Exception {
        PriceUpdateRequest req = new PriceUpdateRequest();
        req.setNewPrice(new BigDecimal("12.00"));

        mockMvc.perform(post("/api/products/" + testProductId + "/price-update")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "1509", roles = {"STAFF"})
    void staff_VoiceConfirmPriceUpdate_Returns403() throws Exception {
        VoiceConfirmRequest req = new VoiceConfirmRequest();
        req.setProductId(testProductId);
        req.setNewPrice(new BigDecimal("15.00"));

        mockMvc.perform(post("/api/voice/confirm-price-update")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "1509", roles = {"STAFF"})
    void staff_GET_Products_Succeeds200() throws Exception {
        mockMvc.perform(get("/api/products"))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "1509", roles = {"STAFF"})
    void staff_Dashboard_DailySales_Returns403() throws Exception {
        mockMvc.perform(get("/api/dashboard/daily-sales?date=2026-11-26"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "1509", roles = {"STAFF"})
    void staff_Dashboard_ProductWiseSales_Returns403() throws Exception {
        mockMvc.perform(get("/api/dashboard/product-wise-sales?date=2026-11-26"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "1509", roles = {"STAFF"})
    void staff_GET_Sales_Returns403() throws Exception {
        mockMvc.perform(get("/api/sales"))
                .andExpect(status().isForbidden());
    }

    // ----------------------------------------------------
    // ADMIN Role -> Can call all protected Admin APIs (200 / 201)
    // ----------------------------------------------------

    @Test
    @WithMockUser(username = "Admin@5780", roles = {"ADMIN"})
    void admin_POST_Products_Succeeds201() throws Exception {
        ProductRequest req = ProductRequest.builder()
                .name("Admin Created Product")
                .sellingPrice(new BigDecimal("99.00"))
                .unit(Unit.PIECE)
                .build();

        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated());
    }

    @Test
    @WithMockUser(username = "Admin@5780", roles = {"ADMIN"})
    void admin_PUT_Products_Succeeds200() throws Exception {
        ProductRequest req = ProductRequest.builder()
                .name("Admin Renamed Product")
                .sellingPrice(new BigDecimal("15.00"))
                .unit(Unit.PIECE)
                .build();

        mockMvc.perform(put("/api/products/" + testProductId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "Admin@5780", roles = {"ADMIN"})
    void admin_DELETE_Products_Succeeds200() throws Exception {
        mockMvc.perform(delete("/api/products/" + testProductId))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "Admin@5780", roles = {"ADMIN"})
    void admin_AdjustInventory_Succeeds200() throws Exception {
        InventoryAdjustRequest req = new InventoryAdjustRequest();
        req.setProductId(testProductId);
        req.setQuantity(new BigDecimal("25"));
        req.setMovementType(MovementType.PURCHASE);

        mockMvc.perform(post("/api/inventory/adjust")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "Admin@5780", roles = {"ADMIN"})
    void admin_PriceUpdate_Succeeds200() throws Exception {
        PriceUpdateRequest req = new PriceUpdateRequest();
        req.setNewPrice(new BigDecimal("18.50"));

        mockMvc.perform(post("/api/products/" + testProductId + "/price-update")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "Admin@5780", roles = {"ADMIN"})
    void admin_VoiceConfirmPriceUpdate_Succeeds200() throws Exception {
        VoiceConfirmRequest req = new VoiceConfirmRequest();
        req.setProductId(testProductId);
        req.setNewPrice(new BigDecimal("19.00"));

        mockMvc.perform(post("/api/voice/confirm-price-update")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "Admin@5780", roles = {"ADMIN"})
    void admin_Dashboard_DailySales_Succeeds200() throws Exception {
        mockMvc.perform(get("/api/dashboard/daily-sales?date=2026-11-26"))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "Admin@5780", roles = {"ADMIN"})
    void admin_Dashboard_ProductWiseSales_Succeeds200() throws Exception {
        mockMvc.perform(get("/api/dashboard/product-wise-sales?date=2026-11-26"))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "Admin@5780", roles = {"ADMIN"})
    void admin_GET_Sales_Succeeds200() throws Exception {
        mockMvc.perform(get("/api/sales"))
                .andExpect(status().isOk());
    }

    @Test
    void public_HealthEndpoint_Succeeds200() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk());
        mockMvc.perform(head("/api/health"))
                .andExpect(status().isOk());
    }
}
