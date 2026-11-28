package com.biaofan.service.impl;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("定时任务：cron 表达式解析")
class ScheduleTaskServiceImplTest {

    @ParameterizedTest
    @DisplayName("支持标准 cron 写法（分 时 日 月 周）")
    @CsvSource(delimiter = '|', value = {
            // 表达式          | 期望的分 | 期望的时（-1 表示不校验）
            "0 8 * * *        | 0  | 8",
            "0 20 * * *       | 0  | 20",
            "0 9 * * 1        | 0  | 9",
            "0 9 1 * *        | 0  | 9",
            "30 */6 * * *     | 30 | -1",
            "0 9 * * 1-5      | 0  | 9",
            "0 9,18 * * *     | 0  | -1",
            "0 0 8 * * *      | 0  | 8"
    })
    void parsesStandardCron(String expression, int expectedMinute, int expectedHour) {
        LocalDateTime next = ScheduleTaskServiceImpl.calcNextFireTime(expression);

        assertNotNull(next, expression);
        assertEquals(expectedMinute, next.getMinute(), expression);
        if (expectedHour >= 0) {
            assertEquals(expectedHour, next.getHour(), expression);
        }
        // 下次触发时间一定在未来
        assertTrue(next.isAfter(LocalDateTime.now()), expression);
    }

    @Test
    @DisplayName("区间步长（5-40/10）：触发分钟只落在 5/15/25/35")
    void rangeWithStepMatchesOnlyInRangeMinutes() {
        LocalDateTime next = ScheduleTaskServiceImpl.calcNextFireTime("5-40/10 * * * *");

        assertNotNull(next);
        // 区间 + 步长：5、15、25、35，不会落在 45、55 等分钟上
        assertTrue(java.util.Set.of(5, 15, 25, 35).contains(next.getMinute()));
    }

    @Test
    @DisplayName("每 5 分钟：下次触发在 5 分钟以内，秒位为 0")
    void everyFiveMinutesIsNear() {
        LocalDateTime next = ScheduleTaskServiceImpl.calcNextFireTime("*/5 * * * *");

        assertNotNull(next);
        assertTrue(next.isBefore(LocalDateTime.now().plusMinutes(6)));
        assertEquals(0, next.getSecond());
    }

    @Test
    @DisplayName("工作日早上 9 点不会落在周末")
    void weekdayExpressionNeverFallsOnWeekend() {
        LocalDateTime next = ScheduleTaskServiceImpl.calcNextFireTime("0 9 * * 1-5");

        assertNotNull(next);
        assertTrue(next.getDayOfWeek().getValue() <= 5);
    }

    @ParameterizedTest
    @DisplayName("无效表达式返回 null")
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "abc", "99 99 * * *", "* * *", "0 8 * * * * *"})
    void invalidExpressionsReturnNull(String expression) {
        assertNull(ScheduleTaskServiceImpl.calcNextFireTime(expression));
    }
}
