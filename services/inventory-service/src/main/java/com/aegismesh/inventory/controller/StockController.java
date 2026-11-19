package com.aegismesh.inventory.controller;

import com.aegismesh.inventory.dto.*;
import com.aegismesh.inventory.service.StockService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/inventory")
@RequiredArgsConstructor
public class StockController {

    private final StockService stockService;

    @PostMapping("/pharmacies")
    @ResponseStatus(HttpStatus.CREATED)
    public PharmacyResponse createPharmacy(
            @Valid
            @RequestBody
            CreatePharmacyRequest request
    ) {
        return stockService
                .createPharmacy(request);
    }

    @GetMapping("/pharmacies")
    public List<PharmacyResponse> getPharmacies() {
        return stockService.getPharmacies();
    }

    @PutMapping("/medicines")
    public StockResponse upsertStock(
            @Valid
            @RequestBody
            UpsertStockRequest request
    ) {
        return stockService
                .upsertStock(request);
    }

    // Patient search, e.g. GET /api/inventory/search?q=para
    @GetMapping("/search")
    public List<StockResponse> searchStock(
            @RequestParam(name = "q", defaultValue = "") String query
    ) {
        return stockService
                .searchStock(query);
    }

    @GetMapping("/medicines/{medicineCode}")
    public List<StockResponse> getStockByMedicine(
            @PathVariable String medicineCode
    ) {
        return stockService
                .getStockByMedicine(medicineCode);
    }

    @GetMapping("/pharmacies/{pharmacyCode}/medicines")
    public List<StockResponse> getPharmacyStock(
            @PathVariable String pharmacyCode
    ) {
        return stockService
                .getPharmacyStock(pharmacyCode);
    }
}