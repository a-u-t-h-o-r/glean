package com.glean.domain.dto;

import java.util.List;

/** 分页包：1-based，恒返 {items,page,size,total,hasNext}（api-spec §0 铁律 5）。 */
public record PagedResult<T>(List<T> items, int page, int size, long total, boolean hasNext) {

    public static <T> PagedResult<T> of(List<T> items, int page, int size, long total) {
        boolean hasNext = (long) page * size < total;
        return new PagedResult<>(items, page, size, total, hasNext);
    }
}