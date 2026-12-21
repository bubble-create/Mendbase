package com.repairsystem.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("building")
public class Building {
    @TableId(type = IdType.AUTO)
    public Long buildingId;
    public String buildingName;
}
