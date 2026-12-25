package com.alumniconnect.auth.repository;

import com.alumniconnect.auth.entity.StoredResume;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface StoredResumeRepository extends JpaRepository<StoredResume, Long> {

    Optional<StoredResume> findByOwnerTypeAndOwnerId(String ownerType, Integer ownerId);

    void deleteByOwnerTypeAndOwnerId(String ownerType, Integer ownerId);
}
