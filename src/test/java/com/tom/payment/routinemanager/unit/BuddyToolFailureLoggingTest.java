package com.tom.payment.routinemanager.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import com.tom.payment.routinemanager.service.aitools.BuddyReadService;
import com.tom.payment.routinemanager.service.aitools.BuddyReadTools;
import com.tom.payment.routinemanager.service.aitools.BuddyToolContext;

@ExtendWith(OutputCaptureExtension.class)
class BuddyToolFailureLoggingTest {

    @Test
    void toolFailureIsLoggedAndStillReturnedToTheModel(CapturedOutput output) {
        UUID userId = UUID.randomUUID();
        BuddyReadService service = mock(BuddyReadService.class);
        when(service.dayPlan(any(), any(LocalDate.class))).thenThrow(new RuntimeException("boom"));

        String result = new BuddyReadTools(service).getDayPlan(new ToolContext(BuddyToolContext.of(userId)), "2026-12-12");

        assertEquals("Not done: boom.", result);
        assertTrue(output.getAll().contains("Buddy tool getDayPlan failed"));
        assertTrue(output.getAll().contains("boom"));
    }
}
