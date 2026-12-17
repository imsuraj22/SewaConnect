package com.repository;

import com.entity.Donation;
import com.entity.DonationStatus;
import com.entity.DonationType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface DonationRepository extends JpaRepository<Donation, Long> {
    List<Donation> findByDonorId(Long donorId);

    // Get all donations for a specific NGO
    List<Donation> findByNgoId(Long ngoId);

    // Get all donations by status (e.g., PENDING, COMPLETED)
    List<Donation> findByDonationStatus(DonationStatus donationStatus);

    // Get all donations of a particular type (e.g., MONEY, PACKAGE, ITEM)
    List<Donation> findByDonationType(DonationType donationType);

    Optional<Donation> findByPaymentOrderId(String paymentOrderId);

    /** Open marketplace in-kind items (not directed to a specific NGO). */
    @Query("""
            SELECT d FROM Donation d
            WHERE d.donationType = :type
              AND d.ngoId IS NULL
              AND d.donationStatus = :status
              AND d.isClaimed = false
            """)
    List<Donation> findOpenUndirectedItems(
            @Param("type") DonationType type,
            @Param("status") DonationStatus status
    );
}
