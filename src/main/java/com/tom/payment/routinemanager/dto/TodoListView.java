package com.tom.payment.routinemanager.dto;

import java.util.List;

/** All open to-dos, newest first, with the most a user may have open. */
public record TodoListView(List<TodoView> todos, int limit) {
}
