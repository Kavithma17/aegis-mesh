package com.aegismesh.inventory.stock.repository;

import com.aegismesh.inventory.stock.domain.Pharmacy;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface PharmacyRepository
        extends JpaRepository<Pharmacy, UUID> {

    Optional<Pharmacy> findByCode(String code);

    boolean existsByCode(String code);
}