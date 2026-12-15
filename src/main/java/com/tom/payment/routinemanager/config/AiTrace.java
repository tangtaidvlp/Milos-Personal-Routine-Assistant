package com.tom.payment.routinemanager.config;

import org.slf4j.MDC;

import lombok.extern.slf4j.Slf4j;

/** Human-readable trace of AI work, phase by phase. Local only: logger "ai.trace" is OFF unless application-local.yml sets DEBUG. */
@Slf4j(topic = "ai.trace")
public final class AiTrace {

    public static final String MDC_PHASE = "aiPhase";

    private AiTrace() {
    }

    public static boolean on() {
        return log.isDebugEnabled();
    }

    /** Tags this thread's AI work (CHECK CHAT REQUEST, COMPACTION). Request threads are cleared by CorrelationIdFilter's MDC.clear(). */
    public static void phase(String phase) {
        MDC.put(MDC_PHASE, phase);
    }

    /** One block: "━━ [PHASE ▸ STAGE] title" then the body indented by 2. Phase defaults to "AI". body may be null/blank (then no body lines). */
    public static void log(String stage, String title, String body) {
        if (!on()) {
            return;
        }
        String phase = MDC.get(MDC_PHASE);
        String text = body == null || body.isBlank() ? "" : "\n" + body.indent(2).stripTrailing();
        log.debug("\n━━ [{} ▸ {}] {}{}", phase == null ? "AI" : phase, stage, title, text);
    }
}
