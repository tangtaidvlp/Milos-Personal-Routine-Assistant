package com.tom.payment.routinemanager.api;

import io.swagger.v3.oas.annotations.Operation;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tom.payment.routinemanager.service.cronjobs.ActivityRetentionJob;
import com.tom.payment.routinemanager.service.cronjobs.DailyTaskSpawningJob;
import com.tom.payment.routinemanager.service.cronjobs.ExpiredSessionCleanupJob;
import com.tom.payment.routinemanager.service.cronjobs.NoticedItemsJob;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/support/cron")
@Profile({"local", "fast", "test"})
@RequiredArgsConstructor
public class CronSupportController {

    private final DailyTaskSpawningJob dailyTaskSpawningJob;
    private final ActivityRetentionJob activityRetentionJob;
    private final NoticedItemsJob noticedItemsJob;
    private final ExpiredSessionCleanupJob expiredSessionCleanupJob;
    private final Clock clock;

    @Operation(summary = "Run daily task spawn")
    @PostMapping("/spawn-daily-task")
    public ResponseEntity<Map<String, Object>> triggerDailyTaskSpawn() {
        dailyTaskSpawningJob.spawnDailyRoutine();

        Map<String, Object> response = new HashMap<>();
        response.put("ok", true);
        response.put("triggeredAt", LocalDateTime.now(clock).toString());
        response.put("message", "Daily task spawn job triggered successfully.");
        return ResponseEntity.ok(response);
    }

    @Operation(summary = "Run activity retention")
    @PostMapping("/activity-retention")
    public ResponseEntity<Map<String, Object>> triggerActivityRetention() {
        activityRetentionJob.deleteExpired();

        Map<String, Object> response = new HashMap<>();
        response.put("ok", true);
        response.put("triggeredAt", LocalDateTime.now(clock).toString());
        response.put("message", "Activity retention job triggered successfully.");
        return ResponseEntity.ok(response);
    }

    @Operation(summary = "Run expired session cleanup")
    @PostMapping("/expired-sessions")
    public ResponseEntity<Map<String, Object>> triggerExpiredSessionCleanup() {
        expiredSessionCleanupJob.deleteExpired();

        Map<String, Object> response = new HashMap<>();
        response.put("ok", true);
        response.put("triggeredAt", LocalDateTime.now(clock).toString());
        response.put("message", "Expired session cleanup triggered successfully.");
        return ResponseEntity.ok(response);
    }

    @Operation(summary = "Run noticed check")
    @PostMapping("/noticed-check")
    public ResponseEntity<Map<String, Object>> triggerNoticedCheck() {
        noticedItemsJob.checkUsers();

        Map<String, Object> response = new HashMap<>();
        response.put("ok", true);
        response.put("triggeredAt", LocalDateTime.now(clock).toString());
        response.put("message", "Noticed-items check triggered successfully.");
        return ResponseEntity.ok(response);
    }
}
