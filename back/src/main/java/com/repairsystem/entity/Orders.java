package com.repairsystem.entity;

import io.swagger.v3.oas.annotations.media.Schema;

public class Orders {
    public Long buildingId;
    public Long orderId;
    public Long roomId;
    public Integer computerNumber;
    public String problem;
    @Schema(description="接单管理员姓名，待接单时为空")
    public String userName;
    public String userPhone;
    public String userEmail;
    public String attachmentId;
    public String status;
    public Long adminId;
    public java.time.Instant submitTime;
    public java.time.Instant completeTime;
    public String remark;
}
