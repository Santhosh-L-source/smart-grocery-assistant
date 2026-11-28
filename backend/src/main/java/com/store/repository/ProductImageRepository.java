package com.store.repository;

import com.store.entity.ProductImage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ProductImageRepository extends JpaRepository<ProductImage, Long> {

    List<ProductImage> findByProductId(Long productId);

    List<ProductImage> findByProductIdAndApprovedTrueOrderByIsPrimaryDescCreatedAtAsc(Long productId);

    List<ProductImage> findByProductIdAndIsPrimaryTrue(Long productId);

    Optional<ProductImage> findFirstByProductIdAndApprovedTrueOrderByIsPrimaryDescCreatedAtAsc(Long productId);

    int countByProductIdAndApprovedTrue(Long productId);

    List<ProductImage> findBySourceAndApprovedFalseOrderByCreatedAtDesc(String source);

    @Query("SELECT pi.product.id, pi.id FROM ProductImage pi WHERE pi.product.id IN :productIds AND pi.approved = true ORDER BY pi.isPrimary DESC, pi.createdAt ASC")
    List<Object[]> findApprovedIdsByProductIdIn(@Param("productIds") List<Long> productIds);

    @Query("SELECT pi FROM ProductImage pi JOIN FETCH pi.product p WHERE p.active = true AND pi.approved = true")
    List<ProductImage> findAllActiveProductImages();

    @Query("SELECT pi FROM ProductImage pi JOIN FETCH pi.product p WHERE pi.source = :source AND pi.approved = false ORDER BY pi.createdAt DESC")
    List<ProductImage> findPendingBySourceWithProduct(@Param("source") String source);
}
