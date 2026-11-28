package com.biaofan.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import java.time.LocalDateTime;

/**
 * 用户实体类
 * 存储系统用户信息，包括用户名、手机号、密码和角色等
 */
@Data
@TableName("user")
public class User {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String username;
    private String phone;
    @JsonIgnore
    private String password;
    private String role = "user"; // default role
    /** active 正常 / banned 封禁 */
    private String status = "active";
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
