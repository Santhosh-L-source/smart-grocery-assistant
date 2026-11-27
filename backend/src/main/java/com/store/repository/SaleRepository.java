package com.store.repository;

import com.store.entity.Sale;
import com.store.enums.SaleStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface SaleRepository extends JpaRepository<Sale, Long> {

    Optional<Sale> findByInvoiceNumber(String invoiceNumber);

    Page<Sale> findByStatusOrderByCreatedAtDesc(SaleStatus status, Pageable pageable);

    @Query("SELECT s FROM Sale s WHERE s.status = :status AND s.createdAt >= :start AND s.createdAt < :end ORDER BY s.createdAt DESC")
    List<Sale> findByStatusAndDateRange(
            @Param("status") SaleStatus status,
            @Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end);

    @Query("SELECT COALESCE(SUM(s.finalAmount), 0) FROM Sale s WHERE s.status = :status AND s.createdAt >= :start AND s.createdAt < :end")
    BigDecimal sumFinalAmountByStatusAndDateRange(
            @Param("status") SaleStatus status,
            @Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end);

    @Query("SELECT s FROM Sale s WHERE s.createdAt >= :start AND s.createdAt < :end ORDER BY s.createdAt DESC")
    Page<Sale> findByDateRange(
            @Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end,
            Pageable pageable);

    Page<Sale> findAllByOrderByCreatedAtDesc(Pageable pageable);
}
