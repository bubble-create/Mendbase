package com.repairsystem.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("class")
public class Room {
    @TableId(value="class_id", type = IdType.AUTO)
    public Long roomId;
    public Long buildingId;
    @com.baomidou.mybatisplus.annotation.TableField("class_name")
    public String roomName;
    public Integer computerEnable;
    public Integer computerDisable;
    public Integer computerTotal;

    public String getRoomName(){
        return this.roomName;
    }
}
