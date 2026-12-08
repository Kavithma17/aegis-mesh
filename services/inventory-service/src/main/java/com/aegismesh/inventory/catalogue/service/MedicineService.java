package com.aegismesh.inventory.catalogue.service;

import com.aegismesh.inventory.catalogue.api.dto.CreateMedicineRequest;
import com.aegismesh.inventory.catalogue.api.dto.MedicineResponse;
import com.aegismesh.inventory.catalogue.api.dto.UpdateMedicineRequest;
import com.aegismesh.inventory.catalogue.domain.Category;
import com.aegismesh.inventory.catalogue.domain.Medicine;
import com.aegismesh.inventory.catalogue.event.MrpLoweredEvent;
import com.aegismesh.inventory.catalogue.repository.MedicineRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;

/*
 * The master catalogue: what each medicine is.
 * Written by the super admin, read by everyone.
 *
 * This module never depends on the stock module.
 * The stock module reads the catalogue (through this
 * service) to check a medicine exists and its MRP.
 */
@Service
@RequiredArgsConstructor
public class MedicineService {

        private final MedicineRepository medicineRepository;
        private final CategoryService categoryService;
        private final ApplicationEventPublisher eventPublisher;

        @Transactional
        public MedicineResponse createMedicine(
                        CreateMedicineRequest request) {

                if (medicineRepository.existsByCode(request.code())) {
                        throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "Medicine already exists: " + request.code());
                }

                Category category = categoryService.getCategoryEntity(
                                request.categorySlug());

                Medicine medicine = Medicine.builder()
                                .code(request.code())
                                .name(request.name().trim())
                                .genericName(request.genericName().trim())
                                .strength(request.strength().trim())
                                .form(request.form())
                                .category(category)
                                .maxRetailPrice(request.maxRetailPrice())
                                .prescriptionRequired(
                                                Boolean.TRUE.equals(request.prescriptionRequired()))
                                .active(true)
                                .build();

                return toMedicineResponse(
                                medicineRepository.save(medicine));
        }

        /*
         * Setting or lowering the MRP publishes MrpLoweredEvent, and
         * the stock module lowers any pharmacy price above it in the
         * same transaction (pricing rule 5).
         */
        @Transactional
        public MedicineResponse updateMedicine(
                        String code,
                        UpdateMedicineRequest request) {

                Medicine medicine = getMedicineEntity(code);

                Category category = categoryService.getCategoryEntity(
                                request.categorySlug());

                BigDecimal oldMrp = medicine.getMaxRetailPrice();
                BigDecimal newMrp = request.maxRetailPrice();
                boolean mrpLowered = newMrp != null
                                && (oldMrp == null || newMrp.compareTo(oldMrp) < 0);

                medicine.setName(request.name().trim());
                medicine.setGenericName(request.genericName().trim());
                medicine.setStrength(request.strength().trim());
                medicine.setForm(request.form());
                medicine.setCategory(category);
                medicine.setMaxRetailPrice(request.maxRetailPrice());
                medicine.setPrescriptionRequired(request.prescriptionRequired());
                medicine.setActive(request.active());

                if (mrpLowered) {
                        eventPublisher.publishEvent(
                                        new MrpLoweredEvent(medicine.getId(), medicine.getCode(), newMrp));
                }

                return toMedicineResponse(medicine);
        }

        // Admin: all medicines, including inactive ones.
        @Transactional(readOnly = true)
        public List<MedicineResponse> getAllMedicines() {

                return medicineRepository.findAllByOrderByNameAsc()
                                .stream()
                                .map(this::toMedicineResponse)
                                .toList();
        }

        // Public: active medicines, optionally in one category.
        @Transactional(readOnly = true)
        public List<MedicineResponse> getActiveMedicines(
                        String categorySlug) {

                List<Medicine> medicines = categorySlug == null || categorySlug.isBlank()
                                ? medicineRepository.findByActiveTrueOrderByNameAsc()
                                : medicineRepository
                                                .findByActiveTrueAndCategory_SlugOrderByNameAsc(
                                                                categorySlug);

                return medicines
                                .stream()
                                .map(this::toMedicineResponse)
                                .toList();
        }

        // Public: one active medicine. Inactive ones are hidden (404).
        @Transactional(readOnly = true)
        public MedicineResponse getActiveMedicine(String code) {

                Medicine medicine = getMedicineEntity(code);

                if (!medicine.isActive()) {
                        throw notFound(code);
                }

                return toMedicineResponse(medicine);
        }

        /*
         * For the stock module: the catalogue entry behind a
         * pharmacy product. Throws 404 when the code is unknown.
         */
        @Transactional(readOnly = true)
        public Medicine getMedicineEntity(String code) {

                return medicineRepository
                                .findByCode(code)
                                .orElseThrow(() -> notFound(code));
        }

        private ResponseStatusException notFound(String code) {

                return new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Medicine not found: " + code);
        }

        private MedicineResponse toMedicineResponse(
                        Medicine medicine) {

                return new MedicineResponse(
                                medicine.getId(),
                                medicine.getCode(),
                                medicine.getName(),
                                medicine.getGenericName(),
                                medicine.getStrength(),
                                medicine.getForm(),
                                medicine.getCategory().getSlug(),
                                medicine.getCategory().getName(),
                                medicine.getMaxRetailPrice(),
                                medicine.isPrescriptionRequired(),
                                medicine.isActive());
        }
}
