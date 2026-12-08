package com.aegismesh.inventory.catalogue.repository;

import com.aegismesh.inventory.catalogue.domain.Medicine;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/*
 * Every list loads the category in the same query
 * (@EntityGraph), so mapping to responses does not
 * run one extra query per medicine.
 */
public interface MedicineRepository
        extends JpaRepository<Medicine, UUID> {

    @EntityGraph(attributePaths = "category")
    Optional<Medicine> findByCode(String code);

    boolean existsByCode(String code);

    // Admin: everything, including inactive medicines.
    @EntityGraph(attributePaths = "category")
    List<Medicine> findAllByOrderByNameAsc();

    // Public: active medicines only.
    @EntityGraph(attributePaths = "category")
    List<Medicine> findByActiveTrueOrderByNameAsc();

    @EntityGraph(attributePaths = "category")
    List<Medicine> findByActiveTrueAndCategory_SlugOrderByNameAsc(
            String categorySlug
    );
}
