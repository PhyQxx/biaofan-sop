package com.biaofan.job;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("定时任务：被指派人配置解析")
class ScheduleTaskJobTest {

    @Test
    @DisplayName("JSON 数组解析为用户 ID 列表")
    void parsesJsonArray() {
        assertEquals(List.of(8L, 9L), ScheduleTaskJob.parseAssigneeIds("[8,9]"));
    }

    @ParameterizedTest
    @DisplayName("为空或格式异常时返回空列表")
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "not json", "{}"})
    void invalidReturnsEmpty(String json) {
        assertTrue(ScheduleTaskJob.parseAssigneeIds(json).isEmpty());
    }
}
