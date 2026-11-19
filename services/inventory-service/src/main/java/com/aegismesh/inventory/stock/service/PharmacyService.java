package com.aegismesh.inventory.stock.service;

import com.aegismesh.inventory.stock.api.dto.CreatePharmacyRequest;
import com.aegismesh.inventory.stock.api.dto.PharmacyResponse;
import com.aegismesh.inventory.stock.domain.Pharmacy;
import com.aegismesh.inventory.stock.repository.PharmacyRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/*
 * Pharmacies: the tenants of the system.
 * Every stock row and reservation belongs to one pharmacy.
 */
@Service
@RequiredArgsConstructor
public class PharmacyService {

    private final PharmacyRepository pharmacyRepository;


    @Transactional
    public PharmacyResponse createPharmacy(
            CreatePharmacyRequest request
    ) {

        if (pharmacyRepository.existsByCode(request.code())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Pharmacy already exists: " + request.code()
            );
        }

        Pharmacy pharmacy = Pharmacy.builder()
                .code(request.code())
                .name(request.name())
                .location(request.location())
                .active(true)
                .build();

        Pharmacy savedPharmacy =
                pharmacyRepository.save(pharmacy);

        return toPharmacyResponse(savedPharmacy);
    }


    @Transactional(readOnly = true)
    public List<PharmacyResponse> getPharmacies() {

        return pharmacyRepository.findAll()
                .stream()
                .map(this::toPharmacyResponse)
                .toList();
    }


    private PharmacyResponse toPharmacyResponse(
            Pharmacy pharmacy
    ) {

        return new PharmacyResponse(
                pharmacy.getId(),
                pharmacy.getCode(),
                pharmacy.getName(),
                pharmacy.getLocation(),
                pharmacy.isActive()
        );
    }
}
