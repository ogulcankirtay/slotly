package com.oglcnkrty.slotly.business;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface BusinessRepository extends JpaRepository<Business, Long> {

	List<Business> findByOwnerIdOrderByNameAsc(Long ownerId);

	Optional<Business> findByIdAndOwnerId(Long id, Long ownerId);

	Optional<Business> findBySlug(String slug);

	boolean existsBySlug(String slug);
}
