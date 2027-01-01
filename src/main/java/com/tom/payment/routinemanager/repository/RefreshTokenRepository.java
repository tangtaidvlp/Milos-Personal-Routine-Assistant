package com.tom.payment.routinemanager.repository;

import com.tom.payment.routinemanager.model.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {
    Optional<RefreshToken> findByTokenVal(String tokenVal);

    // Bulk deletes: two sign-outs at once must not fail on a row the other already removed.
    @Modifying
    @Query("delete from RefreshToken t where t.tokenVal = :tokenVal")
    void deleteByTokenVal(String tokenVal);

    @Modifying
    @Query("delete from RefreshToken t where t.userId = :userId")
    void deleteByUserId(UUID userId);

    @Modifying
    @Query("delete from RefreshToken t where t.expiryDate < :now")
    int deleteByExpiryDateBefore(Instant now);
}
