package com.repairsystem.service;

import com.repairsystem.config.WebSocketStompConfig;
import org.slf4j.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.*;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
class OrderNotifications {
    private static final Logger log = LoggerFactory.getLogger(OrderNotifications.class);
    private final SimpMessagingTemplate broker;
    private final ObjectProvider<JavaMailSender> mail;
    private final String from;

    OrderNotifications(SimpMessagingTemplate broker, ObjectProvider<JavaMailSender> mail,
                       @Value("${repair.mail-from}") String from) {
        this.broker = broker;
        this.mail = mail;
        this.from = from;
    }

    @TransactionalEventListener
    public void changed(OrderService.Change event) {
        if ("OPEN".equals(event.status())) {
            //convertAndSend()：把`payload` 对象自动转成 Message 消息，推送到指定的 WebSocket 目标地址，发给前端订阅的客户端。
            broker.convertAndSend(WebSocketStompConfig.TOPIC, Long.toString(event.orderId()));
            return;
        }
        if ("ACCEPTED".equals(event.status())) {
            broker.convertAndSend(WebSocketStompConfig.QUEUE_CHANGED, "refresh");
        }
        if (event.email() == null || event.email().isBlank()) {
            log.warn("工单 {} 缺少报修人邮箱，未发送状态通知", event.orderId());
            return;
        }
        var sender = mail.getIfAvailable();
        if (sender == null || from.isBlank()) {
            log.warn("工单 {} 未发送邮件。请配置 SPRING_MAIL_HOST 和发件人", event.orderId());
            return;
        }
        var message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(event.email());
        String status = "ACCEPTED".equals(event.status()) ? "已接单" : "已完成";
        message.setSubject("机房报修工单" + status);
        message.setText("您的维修工单 #" + event.orderId() + " " + status + "。");
        try {
            sender.send(message);  // 发送邮件
            log.info("工单 {} 的{}通知已提交给 SMTP 服务器", event.orderId(), status);
        } catch (MailException e) {
            log.warn("工单 {} 邮件通知失败", event.orderId(), e);
        }
    }
}
