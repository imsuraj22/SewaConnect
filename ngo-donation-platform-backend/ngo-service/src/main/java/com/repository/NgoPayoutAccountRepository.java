package com.repository;

import com.entity.NgoPayoutAccount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface NgoPayoutAccountRepository extends JpaRepository<NgoPayoutAccount, Long> {
    Optional<NgoPayoutAccount> findByNgoId(Long ngoId);

    boolean existsByNgoId(Long ngoId);
}
