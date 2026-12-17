package com.tom.payment.routinemanager.service;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.tom.payment.routinemanager.config.LessonProperties;
import com.tom.payment.routinemanager.dto.LessonRequest;
import com.tom.payment.routinemanager.funcs.LessonRules;
import com.tom.payment.routinemanager.model.Lesson;
import com.tom.payment.routinemanager.repository.LessonRepository;
import com.tom.payment.routinemanager.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/**
 * A user's self lessons (specs/F029-self-lessons). {@link #create} counts under a user-row lock,
 * so two saves at once can't pass the cap. Every lookup is scoped by the owner. Lessons never reach Buddy.
 */
@Service
@RequiredArgsConstructor
public class LessonService {

    public static final String NOT_FOUND = "Lesson not found";

    private final LessonRepository repository;
    private final UserRepository userRepository;
    private final LessonProperties properties;
    private final Clock clock;

    /** The user's lessons, newest first. */
    @Transactional(readOnly = true)
    public List<Lesson> list(UUID userId) {
        return repository.findByUserIdOrderByCreatedAtDescIdDesc(userId);
    }

    @Transactional
    public Lesson create(UUID userId, LessonRequest request) {
        String text = normalize(request);
        userRepository.findLockedById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        if (repository.countByUserId(userId) >= properties.maxPerUser()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, LessonRules.limitReached(properties.maxPerUser()));
        }
        OffsetDateTime now = OffsetDateTime.now(clock);
        Lesson lesson = new Lesson();
        lesson.setUserId(userId);
        lesson.setText(text);
        lesson.setCreatedAt(now);
        lesson.setUpdatedAt(now);
        return repository.save(lesson);
    }

    @Transactional
    public Lesson update(UUID userId, UUID lessonId, LessonRequest request) {
        String text = normalize(request);
        Lesson lesson = requireOwned(userId, lessonId);
        lesson.setText(text);
        lesson.setUpdatedAt(OffsetDateTime.now(clock));
        return repository.save(lesson);
    }

    @Transactional
    public void delete(UUID userId, UUID lessonId) {
        repository.delete(requireOwned(userId, lessonId));
    }

    private Lesson requireOwned(UUID userId, UUID lessonId) {
        return repository.findByIdAndUserId(lessonId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, NOT_FOUND));
    }

    private static String normalize(LessonRequest request) {
        try {
            return LessonRules.normalize(request == null ? null : request.text());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }
}
