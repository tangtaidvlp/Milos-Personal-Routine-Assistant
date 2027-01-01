package com.tom.payment.routinemanager.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.tom.payment.routinemanager.model.Todo;

/** Every lookup is scoped by the owner (constitution IV). */
public interface TodoRepository extends JpaRepository<Todo, UUID> {

    List<Todo> findByUserIdAndCompletedAtIsNullOrderByCreatedAtDescIdDesc(UUID userId);

    Slice<Todo> findByUserIdAndCompletedAtIsNotNullOrderByCompletedAtDescIdDesc(UUID userId, Pageable page);

    Optional<Todo> findByIdAndUserId(UUID id, UUID userId);

    long countByUserIdAndCompletedAtIsNull(UUID userId);

    long countByUserIdAndCompletedAtIsNotNull(UUID userId);

    @Modifying
    @Query("update Todo t set t.categoryId = null where t.categoryId = :categoryId")
    void clearCategory(@Param("categoryId") UUID categoryId);
}
