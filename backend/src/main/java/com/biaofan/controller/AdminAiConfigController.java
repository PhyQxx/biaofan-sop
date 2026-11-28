package com.biaofan.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.biaofan.dto.Result;
import com.biaofan.entity.AiModelConfig;
import com.biaofan.mapper.AiModelConfigMapper;
import com.biaofan.service.AiService;
import com.biaofan.service.SopIndexingService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 管理员 AI 模型配置控制器
 * 管理全局 AI 配置（userId = null）
 */
@RestController
@RequestMapping("/api/admin/ai-config")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminAiConfigController {

    private final AiModelConfigMapper configMapper;
    private final AiService aiService;
    private final SopIndexingService sopIndexingService;

    /**
     * 获取所有全局 AI 配置（userId = null）
     */
    /**
     * 重建全部已发布 SOP 的向量索引
     * 更换向量模型或索引异常后执行，后台异步进行
     */
    @PostMapping("/reindex")
    public Result<Map<String, Object>> reindex() {
        sopIndexingService.reindexAll();
        return Result.ok(Map.of("message", "已开始重建索引，将在后台异步执行"));
    }

    @GetMapping("/global")
    public Result<Map<String, Object>> listGlobalConfigs() {
        List<AiModelConfig> list = configMapper.selectList(
            new LambdaQueryWrapper<AiModelConfig>()
                .isNull(AiModelConfig::getUserId)
                .orderByDesc(AiModelConfig::getUpdatedAt)
        );
        // API Key 仅允许写入，不返回给前端
        list.forEach(c -> c.setApiKey(null));
        return Result.ok(Map.of("list", list, "total", list.size()));
    }

    /**
     * 获取所有用户级 AI 配置（API Key 不返回）
     */
    @GetMapping("/users")
    public Result<Map<String, Object>> listUserConfigs() {
        List<AiModelConfig> list = configMapper.selectList(
            new LambdaQueryWrapper<AiModelConfig>()
                .isNotNull(AiModelConfig::getUserId)
                .orderByDesc(AiModelConfig::getUpdatedAt)
        );
        list.forEach(c -> c.setApiKey(null));
        return Result.ok(Map.of("list", list, "total", list.size()));
    }

    /**
     * 创建/更新全局 AI 配置
     */
    @PostMapping("/global")
    public Result<Void> saveGlobalConfig(@RequestBody AiModelConfig config) {
        aiService.saveGlobalConfig(config);
        return Result.ok();
    }

    /**
     * 删除全局 AI 配置
     */
    @DeleteMapping("/global/{id}")
    public Result<Void> deleteGlobalConfig(@PathVariable Long id) {
        aiService.deleteGlobalConfig(id);
        return Result.ok();
    }
}
