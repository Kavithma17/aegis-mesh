package com.aegismesh.inventory.catalogue.seed;

import com.aegismesh.inventory.catalogue.domain.Category;
import com.aegismesh.inventory.catalogue.domain.Medicine;
import com.aegismesh.inventory.catalogue.domain.MedicineForm;
import com.aegismesh.inventory.catalogue.repository.CategoryRepository;
import com.aegismesh.inventory.catalogue.repository.MedicineRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/*
 * Fills an empty catalogue with sample categories and medicines
 * so the storefront has something to show in development.
 *
 * Runs only when aegis.catalogue.seed=true and the categories
 * table is empty, so it never overwrites real data.
 *
 * The MRP values are sample numbers, not official NMRA prices.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@Order(1)
@ConditionalOnProperty(name = "aegis.catalogue.seed", havingValue = "true")
public class CatalogueSeeder implements ApplicationRunner {

    private final CategoryRepository categoryRepository;
    private final MedicineRepository medicineRepository;


    private record SeedMedicine(
            String code,
            String name,
            String genericName,
            String strength,
            MedicineForm form,
            String categorySlug,
            String maxRetailPrice,
            boolean prescriptionRequired
    ) {
    }


    private static final List<Category> CATEGORIES = List.of(
            category("pain-relief", "Pain relief"),
            category("antibiotics", "Antibiotics"),
            category("diabetes", "Diabetes"),
            category("heart-blood-pressure", "Heart and blood pressure"),
            category("allergy", "Allergy"),
            category("cough-cold", "Cough and cold"),
            category("stomach-digestion", "Stomach and digestion"),
            category("vitamins-supplements", "Vitamins and supplements")
    );

    private static final List<SeedMedicine> MEDICINES = List.of(
            new SeedMedicine("PCM500", "Panadol 500mg", "Paracetamol", "500mg", MedicineForm.TABLET, "pain-relief", "6.00", false),
            new SeedMedicine("PCM-SYR120", "Paracetamol Syrup", "Paracetamol", "120mg/5ml", MedicineForm.SYRUP, "pain-relief", "180.00", false),
            new SeedMedicine("IBU400", "Brufen 400mg", "Ibuprofen", "400mg", MedicineForm.TABLET, "pain-relief", "12.00", false),
            new SeedMedicine("AMX250", "Amoxil 250mg", "Amoxicillin", "250mg", MedicineForm.CAPSULE, "antibiotics", "18.00", true),
            new SeedMedicine("AZI500", "Azithromycin 500mg", "Azithromycin", "500mg", MedicineForm.TABLET, "antibiotics", "95.00", true),
            new SeedMedicine("MET500", "Metformin 500mg", "Metformin", "500mg", MedicineForm.TABLET, "diabetes", "4.50", true),
            new SeedMedicine("GLC80", "Gliclazide 80mg", "Gliclazide", "80mg", MedicineForm.TABLET, "diabetes", "7.00", true),
            new SeedMedicine("LOS50", "Losartan 50mg", "Losartan potassium", "50mg", MedicineForm.TABLET, "heart-blood-pressure", "9.00", true),
            new SeedMedicine("AML5", "Amlodipine 5mg", "Amlodipine", "5mg", MedicineForm.TABLET, "heart-blood-pressure", "5.00", true),
            new SeedMedicine("ATV20", "Atorvastatin 20mg", "Atorvastatin", "20mg", MedicineForm.TABLET, "heart-blood-pressure", "14.00", true),
            new SeedMedicine("CTZ10", "Cetirizine 10mg", "Cetirizine", "10mg", MedicineForm.TABLET, "allergy", "5.50", false),
            new SeedMedicine("LOR10", "Loratadine 10mg", "Loratadine", "10mg", MedicineForm.TABLET, "allergy", null, false),
            new SeedMedicine("SAL-INH", "Salbutamol Inhaler", "Salbutamol", "100mcg/dose", MedicineForm.INHALER, "cough-cold", "650.00", true),
            new SeedMedicine("CGH-SYR", "Cough Syrup", "Dextromethorphan", "15mg/5ml", MedicineForm.SYRUP, "cough-cold", null, false),
            new SeedMedicine("OMP20", "Omeprazole 20mg", "Omeprazole", "20mg", MedicineForm.CAPSULE, "stomach-digestion", "8.00", false),
            new SeedMedicine("ORS", "Oral Rehydration Salts", "Oral rehydration salts", "20.5g", MedicineForm.OTHER, "stomach-digestion", "35.00", false),
            new SeedMedicine("VITC500", "Vitamin C 500mg", "Ascorbic acid", "500mg", MedicineForm.TABLET, "vitamins-supplements", null, false),
            new SeedMedicine("FOL5", "Folic Acid 5mg", "Folic acid", "5mg", MedicineForm.TABLET, "vitamins-supplements", "2.00", false)
    );


    @Override
    @Transactional
    public void run(ApplicationArguments args) {

        if (categoryRepository.count() > 0) {
            log.info("Catalogue already has data; skipping seed");
            return;
        }

        Map<String, Category> categories =
                categoryRepository.saveAll(CATEGORIES)
                        .stream()
                        .collect(Collectors.toMap(
                                Category::getSlug,
                                Function.identity()
                        ));

        List<Medicine> medicines = MEDICINES.stream()
                .map(seed -> Medicine.builder()
                        .code(seed.code())
                        .name(seed.name())
                        .genericName(seed.genericName())
                        .strength(seed.strength())
                        .form(seed.form())
                        .category(categories.get(seed.categorySlug()))
                        .maxRetailPrice(
                                seed.maxRetailPrice() == null
                                        ? null
                                        : new BigDecimal(seed.maxRetailPrice())
                        )
                        .prescriptionRequired(seed.prescriptionRequired())
                        .active(true)
                        .build())
                .toList();

        medicineRepository.saveAll(medicines);

        log.info(
                "Seeded catalogue with {} categories and {} medicines",
                categories.size(),
                medicines.size()
        );
    }


    private static Category category(String slug, String name) {
        return Category.builder().slug(slug).name(name).build();
    }
}
