package com.tom.payment.routinemanager.service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.tom.payment.routinemanager.config.AiTrace;
import com.tom.payment.routinemanager.config.BuddyContextProperties;
import com.tom.payment.routinemanager.config.ReflectionProperties;
import com.tom.payment.routinemanager.dto.DayOutcomesView;
import com.tom.payment.routinemanager.funcs.BuddyBaseRules;
import com.tom.payment.routinemanager.funcs.BuddyContextPrompt;
import com.tom.payment.routinemanager.funcs.BuddyContextPrompt.Change;
import com.tom.payment.routinemanager.funcs.BuddyContextPrompt.Data;
import com.tom.payment.routinemanager.funcs.BuddyContextPrompt.Day;
import com.tom.payment.routinemanager.funcs.BuddyContextPrompt.Note;
import com.tom.payment.routinemanager.funcs.BuddyContextPrompt.Noticed;
import com.tom.payment.routinemanager.funcs.BuddyRolePrompt;
import com.tom.payment.routinemanager.funcs.BuddyTonePrompt;
import com.tom.payment.routinemanager.funcs.DayRules;
import com.tom.payment.routinemanager.funcs.HabitSummaryRules;
import com.tom.payment.routinemanager.funcs.JsonFunc;
import com.tom.payment.routinemanager.funcs.TaskDoneRules;
import com.tom.payment.routinemanager.funcs.PersonalGoalPrompt;
import com.tom.payment.routinemanager.funcs.TimeOfDayPrompt;
import com.tom.payment.routinemanager.model.ActivityActor;
import com.tom.payment.routinemanager.model.AppEvent;
import com.tom.payment.routinemanager.model.DailyRoutine;
import com.tom.payment.routinemanager.model.DefaultRoutine;
import com.tom.payment.routinemanager.model.NoticedStatus;
import com.tom.payment.routinemanager.model.PersonalGoal;
import com.tom.payment.routinemanager.model.User;
import com.tom.payment.routinemanager.repository.ActivityRecordRepository;
import com.tom.payment.routinemanager.repository.AppEventRepository;
import com.tom.payment.routinemanager.repository.DailyReflectionRepository;
import com.tom.payment.routinemanager.repository.DailyRoutineRepository;
import com.tom.payment.routinemanager.repository.DefaultRoutineRepository;
import com.tom.payment.routinemanager.repository.NoticedItemRepository;
import com.tom.payment.routinemanager.service.activity.ActivityHistoryService;
import com.tom.payment.routinemanager.service.chat.ChatContext;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Builds the one system text every Buddy call gets (specs/F021-buddy-shared-context, research R2-R5):
 * rules, role, goals, tone, the page in view and the user's recent history, all read from the
 * database on each call, within a size budget. Text formatting lives in the pure funcs classes.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BuddyContextService {

    private static final int HABIT_DAYS = 7;
    private static final DateTimeFormatter AT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final PersonalGoalService goalService;
    private final UserSettingsService settingsService;
    private final UserTimeService userTimeService;
    private final ActivityHistoryService historyService;
    private final DailyReflectionRepository reflectionRepository;
    private final ActivityRecordRepository activityRepository;
    private final NoticedItemRepository noticedRepository;
    private final DailyRoutineRepository dailyRoutineRepository;
    private final DefaultRoutineRepository defaultRoutineRepository;
    private final JsonFunc jsonFunc;
    private final BuddyContextProperties props;
    private final ReflectionProperties reflectionProperties;
    private final Clock clock;
    private final AppEventRepository appEventRepository;
    private final TaskCategoryService taskCategoryService;

    /** @param localTime the user's local time, or null when the client didn't send a valid one */
    @Transactional(readOnly = true)
    public BuddyPrompt build(User user, BuddyCall call, BuddyPage page, LocalTime localTime, ChatContext history) {
        UUID userId = user.getId();
        LocalDate today = userTimeService.today(user);
        List<PersonalGoal> goals = goalService.list(userId);
        BuddyContextPrompt.Parts parts = new BuddyContextPrompt.Parts(
                BuddyBaseRules.TEXT,
                BuddyRolePrompt.forCall(call, reflectionProperties.enabled()),
                PersonalGoalPrompt.format(goals, call.inChat(), false),
                PersonalGoalPrompt.format(goals, call.inChat(), true),
                false,
                BuddyTonePrompt.format(settingsService.buddyTone(userId)),
                pageText(user, page, today),
                data(user, today),
                TimeOfDayPrompt.format(localTime, call == BuddyCall.CHAT ? page.replyKind() : call.kind()),
                BuddyContextPrompt.summaryBlock(history.summary()));
        String text = BuddyContextPrompt.fit(parts, props.maxChars());
        if (AiTrace.on()) {
            BuddyContextPrompt.Data d = parts.data();
            int full = BuddyContextPrompt.assemble(parts).length();
            AiTrace.log("CONTEXT", "data retrieval · " + call + " · page=" + page.getClass().getSimpleName(),
                    "goals=" + goals.size() + " lastDays=" + d.lastDays().size() + " reflectionNotes=" + d.reflectionNotes().size()
                    + " buddyChanges=" + d.buddyChanges().size() + " habits=" + (d.habits() != null ? "yes" : "no")
                    + " noticed=" + d.noticed().size() + " categories=" + d.categories().size()
                    + "\nsystem text: " + text.length() + " / " + props.maxChars() + " chars" + (full > text.length() ? " (cut from " + full + ")" : ""));
        }
        if (text.length() > props.maxChars()) {
            log.debug("Buddy context is {} chars, over the budget of {}", text.length(), props.maxChars());
        }
        return new BuddyPrompt(userId, text);
    }

    private Data data(User user, LocalDate today) {
        UUID userId = user.getId();
        int days = props.historyDays();
        DayOutcomesView outcomes = historyService.dayOutcomes(user, today.minusDays(days), today.minusDays(1));
        List<Day> lastDays = outcomes.days().stream()
                .sorted(Comparator.comparing(DayOutcomesView.Day::date).reversed())
                .map(d -> new Day(d.date().toString(), d.status().name(),
                        d.done().stream().map(DayOutcomesView.TaskRef::name).toList(),
                        d.dropped().stream().map(DayOutcomesView.TaskRef::name).toList()))
                .toList();
        List<Note> notes = !reflectionProperties.enabled() || props.reflectionNotes() == 0 ? List.of()
                : reflectionRepository.findByUser_IdAndFeedbackTextIsNotNullOrderByReflectionDateDesc(
                        userId, Limit.of(props.reflectionNotes())).stream()
                        .map(r -> new Note(r.getReflectionDate().toString(), r.getFeedbackText()))
                        .toList();
        ZoneId zone = userTimeService.zone(user);
        List<Change> changes = props.buddyChanges() == 0 ? List.of()
                : activityRepository.findByUserIdAndActorAndOccurredAtGreaterThanEqualOrderByOccurredAtDesc(
                        userId, ActivityActor.BUDDY, clock.instant().minus(Duration.ofDays(days)),
                        Limit.of(props.buddyChanges())).stream()
                        .map(r -> new Change(AT.format(r.getOccurredAt().atZone(zone)), r.getDay().toString(),
                                r.getKind().name(), r.getTaskName(), r.getDetail()))
                        .toList();
        List<Noticed> noticed = noticedRepository.findByUserIdAndStatusOrderByNoticedOnDescIdAsc(userId, NoticedStatus.ACTIVE)
                .stream().map(n -> new Noticed(n.getNoticedOn().toString(), n.getText())).toList();
        List<AppEvent> events = appEventRepository.findByUserIdAndOccurredAtGreaterThanEqual(userId,
                clock.instant().minus(Duration.ofDays(HABIT_DAYS)));
        return new Data(lastDays, notes, changes, HabitSummaryRules.summarize(events), noticed,
                taskCategoryService.list(userId).stream().map(c -> new BuddyContextPrompt.Category(c.getName(), c.getIncludes())).toList());
    }

    private record TaskLine(String id, String name, String start, int durationMinutes, Boolean completed, String color, String category) {
    }

    private String pageText(User user, BuddyPage page, LocalDate today) {
        String todayLine = "The user's today is " + today + ".";
        return switch (page) {
            case BuddyPage.Today p -> {
                var names = taskCategoryService.namesById(user.getId());
                DailyRoutine routine = dailyRoutineRepository.findByUserAndDate(user, p.date()).orElse(null);
                StringBuilder text = new StringBuilder("## Page in view: Today\nDate in view: " + p.date() + ". " + todayLine + "\n");
                if (DayRules.isPast(p.date(), today)) {
                    text.append("This date is in the past. Do NOT add new tasks or change any task's time schedule (startTime/durationMinutes) for this date. "
                            + "Only completed status, name, or description may be changed. Politely explain this limitation if the user asks to reschedule.\n");
                }
                text.append(routine == null || routine.getTasks().isEmpty()
                        ? "No plan is saved for this day."
                        : "Saved plan for this day (JSON): " + jsonFunc.parseToJson(lines(routine.getTasks().stream()
                                .map(t -> new TaskLine(t.getId().toString(), t.getName(), String.valueOf(t.getStartTime()),
                                        t.getDurationMinutes(), TaskDoneRules.shownDone(t.getCompleted(), p.date(), t.getStartTime(), t.getDurationMinutes(), today,
                                                LocalTime.now(clock.withZone(userTimeService.zone(user)))), t.getColor(), names.get(t.getCategoryId())))
                                .toList(), TaskLine::start)));
                yield text.toString();
            }
            case BuddyPage.DefaultRoutine p -> {
                var names = taskCategoryService.namesById(user.getId());
                DefaultRoutine routine = defaultRoutineRepository.findById(p.routineId())
                        .filter(r -> r.getUser() != null && user.getId().equals(r.getUser().getId()))
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Default routine not found"));
                yield "## Page in view: Default routine\nRoutine id: " + routine.getId() + ", type " + routine.getRoutineType() + ". "
                        + todayLine + "\nTasks (JSON): " + jsonFunc.parseToJson(lines(routine.getTasks().stream()
                                .map(t -> new TaskLine(t.getId().toString(), t.getName(), String.valueOf(t.getStartTime()),
                                        t.getDurationMinutes(), null, t.getColor(), names.get(t.getCategoryId())))
                                .toList(), TaskLine::start));
            }
            case BuddyPage.Reflection p -> "## Page in view: Reflection\nThe reflection is for date: " + p.date()
                    + " (use this exact date in tool calls). " + todayLine
                    + "\nReflection state (tasks = what really happened; plannedTasks = the plan, read only; comparison = plan vs reality) (JSON): "
                    + jsonFunc.parseToJson(p.view());
            case BuddyPage.PersonalTarget p -> "## Page in view: Personal Setting\nThe user is on their Personal Setting page. " + todayLine;
            case BuddyPage.Other p -> "## Page in view: a page with no plan data\nThe user is on a page that shows no plan data. " + todayLine;
        };
    }

    private static List<TaskLine> lines(List<TaskLine> tasks, Function<TaskLine, String> byStart) {
        return tasks.stream().sorted(Comparator.comparing(byStart).thenComparing(TaskLine::name, Comparator.nullsLast(Comparator.naturalOrder()))).toList();
    }
}
