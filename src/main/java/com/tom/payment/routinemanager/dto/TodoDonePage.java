package com.tom.payment.routinemanager.dto;

import java.util.List;

/** One page of done to-dos, last completed first; {@code total} counts every done to-do. */
public record TodoDonePage(List<TodoView> todos, boolean hasMore, long total) {
}
