package com.rehome.rehome.repository;

import com.rehome.rehome.entity.auth.ModeratorProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ModeratorProfileRepository extends JpaRepository<ModeratorProfile, UUID> {
    List<ModeratorProfile> findAllByAccountIdIn(Collection<UUID> accountIds);
}
