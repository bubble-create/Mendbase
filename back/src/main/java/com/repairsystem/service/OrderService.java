package com.repairsystem.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.repairsystem.dao.*;
import com.repairsystem.entity.Orders;
import jakarta.validation.constraints.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class OrderService {
    private static final SecureRandom RANDOM = new SecureRandom();

    public record Created(long orderId, String trackingToken) {}
    public record Progress(long orderId, String status, Instant submitTime, Instant completeTime, String remark,
                           String buildingName, String roomName, Integer computerNumber, String problem,
                           String userPhone, String userEmail, boolean hasPhoto) {}
    @JsonIgnoreProperties("userName")
    public record Report(@Positive long roomId, @Positive int computerNumber, @NotBlank @Size(max=2000) String problem,
            @NotBlank @Size(max=11) String userPhone,
            @NotBlank @Email @Size(max=100) String userEmail, UUID attachmentId) {}
    public record Change(long orderId, String status, String email) {}
    private final OrdersMapper orders;
    private final RoomMapper rooms;
    private final AttachmentMapper attachments;
    private final ApplicationEventPublisher events;

    OrderService(OrdersMapper orders, RoomMapper rooms, AttachmentMapper attachments, ApplicationEventPublisher events) {
        this.orders = orders;
        this.rooms = rooms;
        this.attachments = attachments;
        this.events = events;
    }

    @Transactional
    public Created submit(Report report) {
        var room = rooms.lock(report.roomId());
        if (room == null || report.computerNumber() > room.computerTotal)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "机房或电脑编号无效");
        if (orders.pending(room.roomId, report.computerNumber()) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "这台电脑已有未完成的工单，请在完工后再次报修");
        }
        var order = new Orders();
        order.roomId = room.roomId;
        order.computerNumber = report.computerNumber();
        order.problem = report.problem();
        order.userPhone = report.userPhone();
        order.userEmail = report.userEmail();
        order.attachmentId = report.attachmentId() == null ? null : report.attachmentId().toString();
        order.status = "OPEN";
        order.buildingId = room.buildingId;
        if (order.attachmentId != null && attachments.claim(order.attachmentId) != 1)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "附件不存在或已关联工单");
        if (rooms.disableComputer(room.roomId) != 1) throw conflict();
        byte[] randomBytes = new byte[32];
        RANDOM.nextBytes(randomBytes);
        //把一段随机字节数组编码成 URL 安全的 Base64 字符串，并去掉末尾的 = 填充符
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        orders.insert(order, trackingHash(token));
        events.publishEvent(new Change(order.orderId, order.status, null));
        return new Created(order.orderId, token);
    }

    public Progress progress(long id, String token) {
        var order = trackedOrder(id, token);
        return new Progress(order.orderId, order.status, order.submitTime, order.completeTime, order.remark,
                order.buildingName, order.roomName, order.computerNumber, order.problem, order.userPhone, order.userEmail,
                order.attachmentId != null);
    }

    public AttachmentMapper.Image progressPhoto(long id, String token) {
        var order = trackedOrder(id, token);
        var photo = order.attachmentId == null ? null : attachments.get(order.attachmentId, null);
        if (photo == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "未找到报修照片");
        return photo;
    }

    private OrdersMapper.OrderInfo trackedOrder(long id, String token) {
        byte[] hash = trackingHash(token);
        var order = orders.progress(id, hash, false);
        if (order == null) order = orders.progress(id, hash, true);
        if (order == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "工单或查询凭证无效");
        return order;
    }

    private static byte[] trackingHash(String token) {
        try {
            //SHA-256 是单向哈希算法，输入任意长度数据，都会输出固定 256 位（即 32 个字节） 的结果；原始数据几乎无法反推。
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    @Transactional
    public void accept(long id, long adminId) {
        var order = lock(id, adminId, true);
        if (!"OPEN".equals(order.status)) throw conflict();
        if (orders.accept(id, adminId) != 1) throw conflict();
        events.publishEvent(new Change(id, "ACCEPTED", order.userEmail));
    }

    @Transactional
    public void complete(long id, long adminId, String remark) {
        var order = lock(id, adminId, false);
        if (!"ACCEPTED".equals(order.status)) throw conflict();
        order.status = "COMPLETED";

        orders.archive(id, remark);
        orders.deleteActive(id);
        restoreComputer(order.roomId);
        events.publishEvent(new Change(id, order.status, order.userEmail));
    }

    @Transactional
    public void edit(long id, long adminId, boolean canEditOpen, String problem) {
        var order = orders.lock(id, adminId, canEditOpen);
        if (order == null) {
            if (orders.lockHistory(id, adminId) != null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "已完成的工单不能编辑");
            }
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        orders.editActive(id, problem);
    }

    @Transactional
    public void delete(long id, long adminId, boolean canDeleteOpen) {
        var order = orders.lock(id, adminId, canDeleteOpen);
        if (order != null) {
            orders.deleteActive(id);
            restoreComputer(order.roomId);
        } else {
            order = orders.lockHistory(id, adminId);
            if (order == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            orders.deleteHistory(id);
        }
        if (order.attachmentId != null) attachments.delete(order.attachmentId);
    }

    private void restoreComputer(long id) {
        if (rooms.restoreComputer(id) != 1) throw conflict();
    }

    private Orders lock(long id, long adminId, boolean includeOpen) {
        var order = orders.lock(id, adminId, includeOpen);
        if (order == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return order;
    }

    private ResponseStatusException conflict() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "工单状态已变更，请刷新后重试");
    }
}
