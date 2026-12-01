package com.tom.payment.routinemanager.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.tom.payment.routinemanager.model.NoticedItem;
import com.tom.payment.routinemanager.model.NoticedStatus;

public interface NoticedItemRepository extends JpaRepository<NoticedItem, UUID> {

    List<NoticedItem> findByUserIdAndStatusOrderByNoticedOnDescIdAsc(UUID userId, NoticedStatus status);

    List<NoticedItem> findByUserId(UUID userId);

    Optional<NoticedItem> findByIdAndUserId(UUID id, UUID userId);
}
