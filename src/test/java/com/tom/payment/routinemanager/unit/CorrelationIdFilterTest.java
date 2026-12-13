package com.tom.payment.routinemanager.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import com.tom.payment.routinemanager.config.CorrelationIdFilter;

class CorrelationIdFilterTest {

    private static final String UUID_REGEX = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

    /** Runs the filter and returns {response header, MDC id seen during the chain}. */
    private String[] run(String header) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/x");
        if (header != null) {
            request.addHeader(CorrelationIdFilter.HEADER, header);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> seen = new AtomicReference<>();
        new CorrelationIdFilter().doFilter(request, response,
                (req, res) -> seen.set(MDC.get(CorrelationIdFilter.MDC_CORRELATION_ID)));
        assertThat(MDC.getCopyOfContextMap()).isNullOrEmpty();
        return new String[] {response.getHeader(CorrelationIdFilter.HEADER), seen.get()};
    }

    @Test
    void validIdIsEchoedAndVisibleInMdc() throws Exception {
        assertThat(run("abc-123_X")).containsExactly("abc-123_X", "abc-123_X");
    }

    @Test
    void missingTooLongOrUnsafeIdIsReplacedByUuid() throws Exception {
        for (String bad : new String[] {null, "a".repeat(65), "bad\r\nid"}) {
            String[] result = run(bad);
            assertThat(result[0]).matches(UUID_REGEX);
            assertThat(result[1]).isEqualTo(result[0]);
        }
    }
}
