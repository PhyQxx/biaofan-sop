package com.biaofan.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * 步骤照片的 AI 验证
 * <p>验证需要调用多模态大模型，耗时可达数十秒，因此放在事务提交之后异步执行，
 * 避免占用数据库事务、拖慢打卡接口。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StepImageVerificationService {

    private final SopAiAssistService aiAssistService;

    /**
     * 异步验证步骤照片，结果写回步骤记录，失败只记日志不影响打卡
     *
     * @param userId   执行人ID
     * @param recordId 步骤记录ID
     */
    @Async("taskExecutor")
    public void verifyAsync(Long userId, Long recordId) {
        try {
            aiAssistService.verifyStepImage(userId, recordId);
        } catch (Exception e) {
            log.warn("AI 验证图片失败 recordId={} error={}", recordId, e.getMessage());
        }
    }
}
