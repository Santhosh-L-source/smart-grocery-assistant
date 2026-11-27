package com.store.repository;

import com.store.entity.PriceHistory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface PriceHistoryRepository extends JpaRepository<PriceHistory, Long> {

    Page<PriceHistory> findByProductIdOrderByUpdatedAtDesc(Long productId, Pageable pageable);

    Page<PriceHistory> findAllByOrderByUpdatedAtDesc(Pageable pageable);
}
