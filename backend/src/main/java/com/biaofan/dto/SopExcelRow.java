package com.biaofan.dto;

import com.alibaba.excel.annotation.ExcelProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * SOP Excel 导入导出的行格式
 * 列：序号 | 步骤标题 | 步骤说明 | 预计时长(分钟) | 检查项(分号分隔)
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SopExcelRow {
    @ExcelProperty("序号")
    private Integer order;
    @ExcelProperty("步骤标题")
    private String title;
    @ExcelProperty("步骤说明")
    private String description;
    @ExcelProperty("预计时长(分钟)")
    private String duration;
    @ExcelProperty("检查项(用;分隔)")
    private String checkItems;
}
