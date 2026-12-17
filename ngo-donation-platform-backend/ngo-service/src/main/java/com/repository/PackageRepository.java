package com.repository;

import com.entity.Package;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PackageRepository extends JpaRepository<Package,Long> {

    @Query("SELECT p FROM Package p WHERE p.ngo.id = :ngoId ORDER BY p.id DESC")
    List<Package> findByNgo_Id(@Param("ngoId") Long ngoId);
}
