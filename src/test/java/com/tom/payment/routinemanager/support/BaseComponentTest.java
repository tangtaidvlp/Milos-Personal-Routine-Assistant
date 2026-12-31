package com.tom.payment.routinemanager.support;

import com.tom.payment.routinemanager.service.aitools.BuddyToolContext;
import org.springframework.ai.chat.model.ToolContext;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tom.payment.routinemanager.config.ReflectionProperties;
import com.tom.payment.routinemanager.model.BuddyCheckIn;
import com.tom.payment.routinemanager.model.CheckInStatus;
import com.tom.payment.routinemanager.repository.BuddyCheckInRepository;
import com.tom.payment.routinemanager.service.BuddyAiService;
import com.tom.payment.routinemanager.service.GoalReviewer;
import com.tom.payment.routinemanager.service.chat.ChatSummarizer;

/**
 * Base of every component and integration test (F008, specs/F008-…/contracts/test-harness.md).
 *
 * <p>The whole backend runs for real, including the Spring Security filter chain and
 * the JWT filter. Only the AI provider (mock implementation, spied here) and the clock
 * ({@link MutableClock}) are controlled. All Spring test configuration lives in this
 * class, so every subclass shares one cached application context per run: subclasses
 * must not add Spring test annotations or mock beans (enforced by TestStructureRulesTest).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles(resolver = TestDatabaseProfiles.class)
@Import(TestSupportConfig.class)
public abstract class BaseComponentTest {

    protected static final String PASSWORD = "Test-pass-123";

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected MutableClock clock;

    @Autowired
    protected BuddyCheckInRepository checkIns;

    @Autowired
    protected RecordingMailSender mail;

    @MockitoSpyBean
    protected BuddyAiService buddyAi;

    @MockitoSpyBean
    protected ChatSummarizer chatSummarizer;

    @MockitoSpyBean
    protected GoalReviewer goalReviewer;

    /** Spied so a test can switch Reflection off (F024): {@code doReturn(false).when(reflectionProps).enabled()}. */
    @MockitoSpyBean
    protected ReflectionProperties reflectionProps;

    /** The context Buddy's tools get from the server for this user. */
    protected static ToolContext tools(TestUser user) {
        return new ToolContext(BuddyToolContext.of(user.id()));
    }

    /** Page in view for a Buddy message. */
    protected static Map<String, Object> todayPage(LocalDate date) {
        return Map.of("kind", "TODAY", "date", date.toString());
    }

    protected static Map<String, Object> reflectionPage(LocalDate date) {
        return Map.of("kind", "REFLECTION", "date", date.toString());
    }

    protected static Map<String, Object> routinePage(String routineId) {
        return Map.of("kind", "DEFAULT_ROUTINE", "routineId", routineId);
    }

    protected static final Map<String, Object> PERSONAL_TARGET_PAGE = Map.of("kind", "PERSONAL_TARGET");
    protected static final Map<String, Object> OTHER_PAGE = Map.of("kind", "OTHER");

    /** Sends a message to the user's one Buddy chat from the given page. */
    protected ResultActions sendBuddy(TestUser user, String message, Map<String, Object> page) throws Exception {
        return mvc.perform(as(user, post("/api/v1/users/" + user.id() + "/buddy/messages"),
                Map.of("message", message, "page", page)));
    }

    /** Same, with the user's local time (F015). */
    protected ResultActions sendBuddy(TestUser user, String message, Map<String, Object> page, String localTime) throws Exception {
        return mvc.perform(as(user, post("/api/v1/users/" + user.id() + "/buddy/messages"),
                Map.of("message", message, "page", page, "localTime", localTime)));
    }

    /** The newest page of the user's Buddy history. */
    protected JsonNode buddyHistory(TestUser user) throws Exception {
        return read(mvc.perform(as(user, get("/api/v1/users/" + user.id() + "/buddy/messages"))).andExpect(status().isOk()));
    }

    /** The first-visit check-in call (F023); returns the response body. */
    protected JsonNode checkIn(TestUser user) throws Exception {
        return read(mvc.perform(as(user, post("/api/v1/users/" + user.id() + "/buddy/check-in"))).andExpect(status().isOk()));
    }

    /** Same, with the user's local time. */
    protected JsonNode checkIn(TestUser user, String localTime) throws Exception {
        return read(mvc.perform(as(user, post("/api/v1/users/" + user.id() + "/buddy/check-in"), Map.of("localTime", localTime)))
                .andExpect(status().isOk()));
    }

    /** The user's check-in row of a day, if any. */
    protected java.util.Optional<BuddyCheckIn> checkInRow(TestUser user, LocalDate day) {
        return checkIns.findByUserIdAndDay(user.id(), day);
    }

    /** Stores a check-in row as if an earlier request had left it. */
    protected void seedCheckIn(TestUser user, LocalDate day, CheckInStatus status, int attempts, Instant claimedAt) {
        checkIns.saveAndFlush(new BuddyCheckIn(user.id(), day, status, attempts, claimedAt));
    }

    /** The user's daily default routine (the template Today is copied from). */
    protected String routineId(TestUser user) throws Exception {
        return read(mvc.perform(as(user, get("/api/v1/default-routine/users/" + user.id()))).andExpect(status().isOk()))
                .get("id").asText();
    }

    protected void completeOnboarding(TestUser user) throws Exception {
        mvc.perform(as(user, post("/api/users/" + user.id() + "/onboarding/complete"))).andExpect(status().isOk());
    }

    /** Adds tasks (name, start "HH:mm") to the default routine; returns the routine's tasks as stored. */
    protected JsonNode addRoutineTasks(TestUser user, String routineId, String... nameAndStart) throws Exception {
        List<Map<String, Object>> tasks = new ArrayList<>();
        for (int i = 0; i < nameAndStart.length; i += 2) {
            tasks.add(Map.of("name", nameAndStart[i], "startTime", nameAndStart[i + 1], "durationMinutes", 30));
        }
        return read(mvc.perform(as(user, post("/api/v1/default-routine/" + routineId + "/tasks"), tasks))
                .andExpect(status().isOk()));
    }

    /** Opens the day, which creates its plan from the template when there is none. */
    protected JsonNode openDay(TestUser user, LocalDate date) throws Exception {
        return read(mvc.perform(as(user, get("/api/routine-manager/daily-routine/" + user.id()).param("date", date.toString())))
                .andExpect(status().isOk()));
    }

    /** Marks the day's task with this name done. */
    protected void completeTask(TestUser user, LocalDate date, String name) throws Exception {
        markTask(user, date, name, true);
    }

    /** Marks the day's task with this name not done (an untouched task counts as done once its day is finished). */
    protected void dropTask(TestUser user, LocalDate date, String name) throws Exception {
        markTask(user, date, name, false);
    }

    private void markTask(TestUser user, LocalDate date, String name, boolean completed) throws Exception {
        for (JsonNode task : openDay(user, date).get("tasks")) {
            if (name.equals(task.get("name").asText())) {
                mvc.perform(as(user, put("/api/routine-manager/daily-routine/tasks"), List.of(Map.of(
                                "id", task.get("id").asText(), "name", name, "startTime", task.get("startTime").asText(),
                                "durationMinutes", task.get("durationMinutes").asInt(), "completed", completed))))
                        .andExpect(status().isOk());
                return;
            }
        }
        throw new AssertionError("no task " + name + " on " + date);
    }

    protected final ObjectMapper json = new ObjectMapper();

    @AfterEach
    void resetClock() {
        clock.reset();
        mail.recover();
    }

    private static final Pattern CODE = Pattern.compile("\\b\\d{6}\\b");

    /** The code in the newest email to this address. */
    protected String latestCode(String email) {
        Matcher code = CODE.matcher(mail.sentTo(email).getLast().getText());
        assertTrue(code.find(), "no code in the email");
        return code.group();
    }

    /** Registers a fresh user and verifies the email, which signs them in, through the public API. */
    protected TestUser newUser(String prefix) throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        String email = prefix + "-" + tag + "@example.test";
        String username = prefix + "-" + tag;

        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("email", email, "username", username, "password", PASSWORD))))
                .andExpect(status().isCreated());

        JsonNode login = read(mvc.perform(post("/api/v1/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("email", email, "password", PASSWORD, "code", latestCode(email)))))
                .andExpect(status().isOk()));

        return new TestUser(
                UUID.fromString(login.at("/user/id").asText()),
                email,
                username,
                PASSWORD,
                login.get("accessToken").asText());
    }

    protected TestUser newUser() throws Exception {
        return newUser("user");
    }

    /** Sends the request as the given user (real bearer token). */
    protected static MockHttpServletRequestBuilder as(TestUser user, MockHttpServletRequestBuilder request) {
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + user.accessToken());
    }

    /** Sends a JSON body as the given user. */
    protected MockHttpServletRequestBuilder as(TestUser user, MockHttpServletRequestBuilder request, Object body)
            throws Exception {
        return as(user, request).contentType(MediaType.APPLICATION_JSON).content(body(body));
    }

    protected String body(Object value) throws Exception {
        return value instanceof String s ? s : json.writeValueAsString(value);
    }

    /**
     * Expects a refusal with this status and the one error body every endpoint returns
     * ({@code ApiError}: exactly {@code status, error, message, timestamp}). Use it for
     * every 4xx/5xx assertion instead of {@code status().isXxx()}; TestStructureRulesTest
     * enforces that. Check the message text separately where the flow promises one.
     */
    protected static ResultMatcher error(HttpStatus expected) {
        return result -> {
            MockHttpServletResponse response = result.getResponse();
            assertEquals(expected.value(), response.getStatus(), "HTTP status");
            String contentType = response.getContentType();
            assertNotNull(contentType, "error response has no body");
            assertTrue(MediaType.APPLICATION_JSON.isCompatibleWith(MediaType.parseMediaType(contentType)),
                    "error body is not JSON: " + contentType);

            JsonNode body = ERROR_JSON.readTree(response.getContentAsString());
            Set<String> fields = new TreeSet<>();
            body.fieldNames().forEachRemaining(fields::add);
            assertEquals(ERROR_FIELDS, fields, "error body fields");
            assertEquals(expected.value(), body.get("status").asInt(), "status field");
            assertEquals(expected.getReasonPhrase(), body.get("error").asText(), "error field");
            assertFalse(body.get("message").asText().isBlank(), "message field is blank");
            assertDoesNotThrow(() -> Instant.parse(body.get("timestamp").asText()), "timestamp is not ISO-8601");
        };
    }

    private static final Set<String> ERROR_FIELDS = new TreeSet<>(Set.of("status", "error", "message", "timestamp"));
    private static final ObjectMapper ERROR_JSON = new ObjectMapper();

    protected JsonNode read(ResultActions result) throws Exception {
        String content = result.andReturn().getResponse().getContentAsString();
        return content.isEmpty() ? json.nullNode() : json.readTree(content);
    }
}
