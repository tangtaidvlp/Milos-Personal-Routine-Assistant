package com.tom.payment.routinemanager.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.tom.payment.routinemanager.model.Lesson;

/** Every lookup is scoped by the owner (constitution IV). */
public interface LessonRepository extends JpaRepository<Lesson, UUID> {

    List<Lesson> findByUserIdOrderByCreatedAtDescIdDesc(UUID userId);

    Optional<Lesson> findByIdAndUserId(UUID id, UUID userId);

    long countByUserId(UUID userId);
}
