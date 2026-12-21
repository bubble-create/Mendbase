package com.repairsystem.config;

import com.repairsystem.security.TokenService;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.*;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.config.*;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.messaging.support.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.socket.config.annotation.*;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

@Configuration
@EnableWebSocketMessageBroker
public class WebSocketStompConfig implements WebSocketMessageBrokerConfigurer {
    public static final String TOPIC = "/topic/receiveOrder";
    public static final String QUEUE_CHANGED = "/topic/orderQueueChanged";
    private final TokenService tokens;
    private final Map<String, String> credentials = new ConcurrentHashMap<>();

    WebSocketStompConfig(TokenService tokens) { this.tokens = tokens; }

    // 1. 开启简单的内存广播器 (SimpleBroker)
    //       凡是前端订阅以 /topic 开头的地址，都交给广播器处理
    @Override
    public void configureMessageBroker(MessageBrokerRegistry broker) {
        broker.enableSimpleBroker("/topic");
    }

    //2.前端建立连接的端点地址：ws://localhost:8080/ws
    @Override
    public void registerStompEndpoints(StompEndpointRegistry endpoints) {
        endpoints.addEndpoint("/ws");
    }


    //在建立连接和发送消息的过程中，进行身份认证（Authentication）和权限校验（Authorization），
    // 防止未授权的用户连上你的 WebSocket，或者订阅不该看的频道。
    @Override
    public void configureClientInboundChannel(ChannelRegistration channel) {
        channel.interceptors(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel target) {
                var frame = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
                if (frame == null || frame.getCommand() == null) return message;
                switch (frame.getCommand()) {
                    case CONNECT, STOMP -> {
                        String header = frame.getFirstNativeHeader("Authorization");
                        var user = tokens.authenticate(header);
                        if (user == null) throw new AccessDeniedException("Login required");
                        frame.setUser(user);
                        credentials.put(frame.getSessionId(), header);
                    }
                    case SUBSCRIBE -> {
                        if ((!TOPIC.equals(frame.getDestination()) && !QUEUE_CHANGED.equals(frame.getDestination())) ||
                                tokens.authenticate(credentials.get(frame.getSessionId())) == null)
                            throw new AccessDeniedException("Subscription denied");
                    }
                    case DISCONNECT, UNSUBSCRIBE -> { }
                    default -> throw new AccessDeniedException("Unsupported client command");
                }
                return message;
            }
        });
    }

    @Override
    public void configureClientOutboundChannel(ChannelRegistration channel) {
        channel.interceptors(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel target) {
                var headers = message.getHeaders();
                if (SimpMessageHeaderAccessor.getMessageType(headers) == SimpMessageType.MESSAGE) {
                    String session = SimpMessageHeaderAccessor.getSessionId(headers);
                    if (session == null || tokens.authenticate(credentials.get(session)) == null) return null;
                }
                return message;
            }
        });
    }

    @EventListener
    public void disconnected(SessionDisconnectEvent event) {
        credentials.remove(event.getSessionId());
    }
}
