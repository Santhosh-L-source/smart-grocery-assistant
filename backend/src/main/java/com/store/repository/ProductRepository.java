package com.store.repository;

import com.store.entity.Product;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ProductRepository extends JpaRepository<Product, Long> {

    Optional<Product> findByIdAndActiveTrue(Long id);

    Optional<Product> findByBarcodeAndActiveTrue(String barcode);

    Optional<Product> findByQrCodeAndActiveTrue(String qrCode);

    Page<Product> findByActiveTrue(Pageable pageable);

    boolean existsByBarcodeAndActiveTrue(String barcode);

    boolean existsByQrCodeAndActiveTrue(String qrCode);

    boolean existsByBarcodeAndIdNotAndActiveTrue(String barcode, Long id);

    boolean existsByQrCodeAndIdNotAndActiveTrue(String qrCode, Long id);

    @Query("SELECT p FROM Product p WHERE p.active = true AND " +
            "(LOWER(p.name) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(p.brand) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(p.category) LIKE LOWER(CONCAT('%', :query, '%')))")
    Page<Product> search(@Param("query") String query, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Product p WHERE p.id = :id AND p.active = true")
    Optional<Product> findByIdForUpdate(@Param("id") Long id);

    @Query("SELECT DISTINCT p.category FROM Product p WHERE p.active = true AND p.category IS NOT NULL AND TRIM(p.category) <> '' ORDER BY p.category")
    List<String> findDistinctActiveCategories();
}
