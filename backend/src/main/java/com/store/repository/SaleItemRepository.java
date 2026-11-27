package com.store.repository;

import com.store.entity.SaleItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface SaleItemRepository extends JpaRepository<SaleItem, Long> {

    List<SaleItem> findBySaleId(Long saleId);

    @Query("SELECT si.productNameSnapshot, si.unitSnapshot, SUM(si.quantity) " +
            "FROM SaleItem si JOIN si.sale s " +
            "WHERE s.status = com.store.enums.SaleStatus.COMPLETED " +
            "AND s.createdAt >= :start AND s.createdAt < :end " +
            "GROUP BY si.productNameSnapshot, si.unitSnapshot " +
            "ORDER BY SUM(si.quantity) DESC")
    List<Object[]> findProductWiseSales(
            @Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end);
}
