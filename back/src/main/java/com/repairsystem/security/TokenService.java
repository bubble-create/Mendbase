package com.repairsystem.security;

import com.repairsystem.dao.AdministratorMapper;
import com.repairsystem.entity.Administrator;
import java.security.SecureRandom;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class TokenService {
    private static final String PREFIX = "repair:token:";
    private final SecureRandom random = new SecureRandom();
    private final AdministratorMapper accounts;
    private final PasswordEncoder encoder;
    private final StringRedisTemplate redis;
    private final Duration ttl;
    private final String dummyHash;

    TokenService(AdministratorMapper accounts, PasswordEncoder encoder, StringRedisTemplate redis,
                 @Value("${repair.token-ttl}") Duration ttl) {
        this.accounts = accounts;
        this.encoder = encoder;
        this.redis = redis;
        this.ttl = ttl;
        this.dummyHash = encoder.encode("unused-password");
    }

    public record LoginResult(String accessToken, String tokenType, long expiresIn, long adminId, String role) {}

    public LoginResult login(String phone, String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "手机号或密码错误");
        }
        Administrator account = accounts.byPhone(phone);
        if (!encoder.matches(password, account == null ? dummyHash : account.adminPassword) || account == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "手机号或密码错误");
        }
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        redis.opsForValue().set(PREFIX + token, account.adminId + ":" + account.tokenVersion, ttl);
        return new LoginResult(token, "Bearer", ttl.toSeconds(), account.adminId, account.role);
    }

    public Authentication authenticate(String header) {
        // 1. 校验header格式：不为空，并且匹配 Bearer + 空格 + 43位token
        if (header == null || !header.matches("(?i:Bearer) [A-Za-z0-9_-]{43}"))
            return null;

        // 2. 切掉前面 "Bearer " 7个字符，拿到token字符串，拼接前缀去Redis查询
        String value = redis.opsForValue().get(PREFIX + header.substring(7));
        if (value == null)
            return null;

        // 3. Redis存的格式：adminId:tokenVersion，按冒号分割，最多分成2段
        String[] parts = value.split(":", 2);

        // 4. parts[0]是管理员id字符串，转Long去数据库查管理员信息
        Administrator account = accounts.byId(Long.parseLong(parts[0]));

        // 5. 多重校验：账号存在、分割成功、版本号一致
        if (account == null || parts.length != 2 || !parts[1].equals(account.tokenVersion.toString()))
            return null;

        // 6. 校验全部通过，构造SpringSecurity标准Authentication对象返回
        return UsernamePasswordAuthenticationToken.authenticated(
                account.adminId.toString(),
                null,
                List.of(new SimpleGrantedAuthority("ROLE_" + account.role))
        );
    }


    public void logout(String header) {
        redis.delete(PREFIX + header.substring(7));
    }
}
