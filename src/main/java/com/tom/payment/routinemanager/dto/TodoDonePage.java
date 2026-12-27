package com.tom.payment.routinemanager.dto;

import java.util.List;

/** One page of done to-dos, last completed first. */
public record TodoDonePage(List<TodoView> todos, boolean hasMore) {
}
