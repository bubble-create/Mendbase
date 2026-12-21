package com.repairsystem.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;

@TableName("administrator")
public class Administrator {
    @TableId(type = IdType.AUTO)
    public Long adminId;
    public String adminPhone;
    public String adminName;
    public String adminEmail;
    @JsonIgnore
    public String adminPassword;
    @JsonIgnore
    public Integer roleId;
    @com.baomidou.mybatisplus.annotation.TableField(exist=false)
    public String role;
    @JsonIgnore
    public Long tokenVersion;
}
