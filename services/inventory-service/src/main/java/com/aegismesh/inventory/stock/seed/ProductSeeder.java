package com.aegismesh.inventory.stock.seed;

import com.aegismesh.inventory.catalogue.domain.Medicine;
import com.aegismesh.inventory.catalogue.repository.MedicineRepository;
import com.aegismesh.inventory.stock.domain.Pharmacy;
import com.aegismesh.inventory.stock.domain.PharmacyProduct;
import com.aegismesh.inventory.stock.repository.PharmacyProductRepository;
import com.aegismesh.inventory.stock.repository.PharmacyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/*
 * Gives every active pharmacy a shelf of catalogue medicines
 * so the storefront can be tried in development.
 *
 * Runs after CatalogueSeeder, only when aegis.stock.seed=true
 * and there are no products yet. Creates two pharmacies if
 * there are none.
 *
 * Prices: the MRP (or 100.00 without one), 5% cheaper at each
 * following pharmacy, so comparing pharmacies shows a difference.
 * A few products are out of stock or unlisted on purpose.
 */
@Slf4j
@Component
@Order(2)
@RequiredArgsConstructor
@ConditionalOnProperty(name = "aegis.stock.seed", havingValue = "true")
public class ProductSeeder implements ApplicationRunner {

    private static final BigDecimal DEFAULT_PRICE = new BigDecimal("100.00");

    private final PharmacyRepository pharmacyRepository;
    private final PharmacyProductRepository productRepository;
    private final MedicineRepository medicineRepository;


    @Override
    @Transactional
    public void run(ApplicationArguments args) {

        if (productRepository.count() > 0) {
            log.info("Pharmacy products already exist; skipping seed");
            return;
        }

        if (pharmacyRepository.count() == 0) {
            pharmacyRepository.saveAll(List.of(
                    Pharmacy.builder().code("PH001").name("City Pharmacy").location("Colombo 07").active(true).build(),
                    Pharmacy.builder().code("PH002").name("Hill Pharmacy").location("Kandy").active(true).build()
            ));
        }

        List<Pharmacy> pharmacies = pharmacyRepository.findAll().stream()
                .filter(Pharmacy::isActive)
                .toList();
        List<Medicine> medicines = medicineRepository.findByActiveTrueOrderByNameAsc();

        List<PharmacyProduct> products = new ArrayList<>();

        for (int p = 0; p < pharmacies.size(); p++) {
            for (int m = 0; m < medicines.size(); m++) {
                Medicine medicine = medicines.get(m);
                BigDecimal base = medicine.getMaxRetailPrice() != null
                        ? medicine.getMaxRetailPrice()
                        : DEFAULT_PRICE;
                BigDecimal discount = BigDecimal.ONE.subtract(new BigDecimal("0.05").multiply(BigDecimal.valueOf(p % 3)));

                products.add(PharmacyProduct.builder()
                        .pharmacy(pharmacies.get(p))
                        .medicine(medicine)
                        .price(base.multiply(discount).setScale(2, RoundingMode.HALF_UP))
                        .onHandQuantity((p * 7 + m * 13) % 60)   // some land on 0
                        .reservedQuantity(0)
                        .listed((p + m) % 9 != 8)                // a few unlisted
                        .build());
            }
        }

        productRepository.saveAll(products);

        log.info("Seeded {} products across {} pharmacies", products.size(), pharmacies.size());
    }
}
