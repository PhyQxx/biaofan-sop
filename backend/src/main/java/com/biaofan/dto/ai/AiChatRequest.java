package com.biaofan.dto.ai;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * AI 对话请求
 * 模型与接口地址只取已保存的配置，请求中不接受模型、地址、密钥等覆盖字段
 */
@Data
public class AiChatRequest {
    /** 系统提示词（可选） */
    private String systemPrompt;
    /** 消息内容 */
    @NotBlank(message = "内容不能为空")
    @Size(max = 8000, message = "内容不能超过8000字符")
    private String content;
    /** 温度参数 */
    private Float temperature;
}
