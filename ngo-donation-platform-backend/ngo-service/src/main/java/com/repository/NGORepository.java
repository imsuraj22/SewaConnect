package com.repository;

import com.entity.NGO;
import com.entity.NGOStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface NGORepository extends JpaRepository<NGO, Long> {

    List<NGO> findByNameContainingIgnoreCase(String name);
    List<NGO> findByAddressContainingIgnoreCase(String address);
    List<NGO> findByStatus(NGOStatus status);

    Optional<NGO> findByUserId(Long userId);

    /** Serialize no-show streak / ban updates when multiple claims expire together. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT n FROM NGO n WHERE n.id = :id")
    Optional<NGO> findByIdForUpdate(@Param("id") Long id);
}
