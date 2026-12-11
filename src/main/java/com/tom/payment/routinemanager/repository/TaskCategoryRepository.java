package com.tom.payment.routinemanager.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.tom.payment.routinemanager.model.TaskCategory;

/** Every lookup is scoped by the owner (constitution IV). */
@Repository
public interface TaskCategoryRepository extends JpaRepository<TaskCategory, UUID> {

    List<TaskCategory> findByUserIdOrderByNameAsc(UUID userId);

    Optional<TaskCategory> findByIdAndUserId(UUID id, UUID userId);

    boolean existsByUserIdAndNameIgnoreCase(UUID userId, String name);

    long countByUserId(UUID userId);

    Optional<TaskCategory> findByUserIdAndNameIgnoreCase(UUID userId, String name);
}
