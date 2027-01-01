package com.tom.payment.routinemanager.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.tom.payment.routinemanager.model.PasswordReset;

public interface PasswordResetRepository extends JpaRepository<PasswordReset, UUID> {
}
