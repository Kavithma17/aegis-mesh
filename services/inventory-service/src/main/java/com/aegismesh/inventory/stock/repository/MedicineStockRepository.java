package com.aegismesh.inventory.stock.repository;

import com.aegismesh.inventory.stock.domain.MedicineStock;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MedicineStockRepository
        extends JpaRepository<MedicineStock, UUID> {

    Optional<MedicineStock> findByPharmacy_CodeAndMedicineCode(
            String pharmacyCode,
            String medicineCode
    );

    List<MedicineStock> findByMedicineCodeOrderByPharmacy_Code(
            String medicineCode
    );

    List<MedicineStock> findByPharmacy_Code(
            String pharmacyCode
    );

    /*
     * Patient search: matches part of the medicine name or code,
     * ignoring case, in active pharmacies only. The pharmacy with
     * the most available stock comes first.
     *
     * The caller escapes '%', '_' and '\' in the search term,
     * so they are matched literally.
     */
    @Query("""
            select stock
            from MedicineStock stock
            join fetch stock.pharmacy pharmacy
            where pharmacy.active = true
              and (lower(stock.medicineName) like lower(:pattern) escape '\\'
                or lower(stock.medicineCode) like lower(:pattern) escape '\\')
            order by (stock.onHandQuantity - stock.reservedQuantity) desc,
                     pharmacy.name
            """)
    List<MedicineStock> search(
            @Param("pattern") String pattern,
            Pageable pageable
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
@Query("""
        select stock
        from MedicineStock stock
        join fetch stock.pharmacy pharmacy
        where pharmacy.code = :pharmacyCode
          and stock.medicineCode = :medicineCode
        """)
Optional<MedicineStock> findForUpdate(
        @Param("pharmacyCode") String pharmacyCode,
        @Param("medicineCode") String medicineCode
);
}