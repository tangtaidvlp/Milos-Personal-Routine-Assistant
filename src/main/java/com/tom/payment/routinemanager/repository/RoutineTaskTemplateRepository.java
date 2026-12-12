package com.tom.payment.routinemanager.repository;

import com.tom.payment.routinemanager.model.DefaultRoutine;
import com.tom.payment.routinemanager.model.RoutineTaskTemplate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface RoutineTaskTemplateRepository extends JpaRepository<RoutineTaskTemplate, UUID> {

    List<RoutineTaskTemplate> findByDefaultRoutine(DefaultRoutine routine);

    @Modifying
    @Query("update RoutineTaskTemplate t set t.categoryId = null where t.categoryId = :categoryId")
    void clearCategory(@Param("categoryId") UUID categoryId);
}
