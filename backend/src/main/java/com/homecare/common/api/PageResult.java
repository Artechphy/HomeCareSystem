package com.homecare.common.api;

import java.util.List;
import java.util.function.Function;

import com.baomidou.mybatisplus.core.metadata.IPage;

public record PageResult<T>(List<T> items, long total, long page, long pageSize) {
    public static <S, T> PageResult<T> from(IPage<S> page, Function<? super S, T> map) {
        return new PageResult<>(page.getRecords().stream().map(map).toList(),
                page.getTotal(), page.getCurrent(), page.getSize());
    }
}
