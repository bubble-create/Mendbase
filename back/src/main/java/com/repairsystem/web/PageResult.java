package com.repairsystem.web;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public record PageResult<T>(long page, long size, long total, List<T> items) {
    public static <T> Page<T> request(int page, int size) {
        if (page < 1 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "page 至少为 1，size 范围为 1 至 100");
        }
        return new Page<>(page, size);
    }

    public static <T> PageResult<T> of(IPage<T> result) {
        return new PageResult<>(result.getCurrent(), result.getSize(), result.getTotal(), result.getRecords());
    }
}
