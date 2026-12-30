package com.tom.payment.routinemanager.dto;

import java.time.LocalDate;
import java.time.LocalTime;

import com.fasterxml.jackson.annotation.JsonFormat;

/** Body of "put a to-do on the timeline". */
public record TodoScheduleRequest(LocalDate date, @JsonFormat(pattern = "HH:mm") LocalTime startTime) {
}
