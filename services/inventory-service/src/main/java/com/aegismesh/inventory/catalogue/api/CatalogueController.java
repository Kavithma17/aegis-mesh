package com.aegismesh.inventory.catalogue.api;

import com.aegismesh.inventory.catalogue.api.dto.CategoryResponse;
import com.aegismesh.inventory.catalogue.api.dto.MedicineResponse;
import com.aegismesh.inventory.catalogue.service.CategoryService;
import com.aegismesh.inventory.catalogue.service.MedicineService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/*
 * Public, read-only catalogue for patients and the storefront.
 *
 * Medicines live under /catalogue/ so they do not clash with
 * the stock endpoints under /api/inventory/medicines.
 */
@RestController
@RequestMapping("/api/inventory")
@RequiredArgsConstructor
public class CatalogueController {

    private final CategoryService categoryService;
    private final MedicineService medicineService;


    @GetMapping("/categories")
    public List<CategoryResponse> getCategories() {
        return categoryService.getCategories();
    }

    // e.g. GET /api/inventory/catalogue/medicines?category=pain-relief
    @GetMapping("/catalogue/medicines")
    public List<MedicineResponse> getMedicines(
            @RequestParam(name = "category", required = false)
            String categorySlug
    ) {
        return medicineService.getActiveMedicines(categorySlug);
    }

    @GetMapping("/catalogue/medicines/{code}")
    public MedicineResponse getMedicine(
            @PathVariable String code
    ) {
        return medicineService.getActiveMedicine(code);
    }
}
