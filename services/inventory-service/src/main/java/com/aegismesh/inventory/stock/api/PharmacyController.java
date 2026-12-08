package com.aegismesh.inventory.stock.api;

import com.aegismesh.inventory.stock.api.dto.CreatePharmacyRequest;
import com.aegismesh.inventory.stock.api.dto.PharmacyResponse;
import com.aegismesh.inventory.stock.service.PharmacyService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/inventory/pharmacies")
@RequiredArgsConstructor
public class PharmacyController {

    private final PharmacyService pharmacyService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PharmacyResponse createPharmacy(
            @Valid
            @RequestBody
            CreatePharmacyRequest request
    ) {
        return pharmacyService
                .createPharmacy(request);
    }

    @GetMapping
    public List<PharmacyResponse> getPharmacies() {
        return pharmacyService.getPharmacies();
    }
}
