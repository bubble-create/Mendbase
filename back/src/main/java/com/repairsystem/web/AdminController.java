package com.repairsystem.web;

import com.repairsystem.dao.AdministratorMapper;
import com.repairsystem.entity.Administrator;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admins")
@SecurityRequirement(name="bearer")
public class AdminController {
    public enum Role { SUPER_ADMIN, ADMIN }
    public record AccountInput(@NotBlank @Size(max=50) String name, @NotBlank @Size(max=11) String phone,
            @NotBlank @Email @Size(max=255) String email, @Size(min=8, max=72) String password, @NotNull Role role) {}

    private final AdministratorMapper accounts;
    private final PasswordEncoder encoder;

    AdminController(AdministratorMapper accounts, PasswordEncoder encoder) {
        this.accounts = accounts;
        this.encoder = encoder;
    }

    @Bean
    ApplicationRunner bootstrap(@Value("${repair.bootstrap.phone}") String phone,
                                @Value("${repair.bootstrap.password}") String password,
                                @Value("${repair.bootstrap.email}") String email) {
        return args -> {
            if (accounts.count() != 0 || (phone.isBlank() && password.isBlank())) return;
            if (phone.isBlank() || phone.length() > 11) throw new IllegalArgumentException("初始管理员手机号无效");
            try {
                create(new AccountInput("初始管理员", phone, email, password, Role.SUPER_ADMIN));
            } catch (DuplicateKeyException ex) {
                if (accounts.countByPhoneAndRoleId(phone, accounts.roleId("SUPER_ADMIN")) == 0) throw ex;
            }
        };
    }

    @GetMapping
    public PageResult<Administrator> list(@RequestParam(defaultValue="1") int page,
            @RequestParam(defaultValue="20") int size, @RequestParam(required=false) String name) {
        return PageResult.of(accounts.list(PageResult.request(page, size), name));
    }

    @GetMapping("/{id}")
    public Administrator get(@PathVariable long id) {
        var account = accounts.byId(id);
        if (account == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return account;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Administrator create(@Valid @RequestBody AccountInput input) {
        var account = new Administrator();
        account.adminPhone = input.phone();
        account.adminName = input.name();
        account.adminEmail = input.email();
        account.role = input.role().name();
        account.roleId = accounts.roleId(account.role);
        account.adminPassword = encode(input.password());
        accounts.insert(account);
        return account;
    }

    private String encode(String password) {
        if (password == null || password.isBlank() || password.length() < 8 ||
                password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "密码至少 8 个字符，UTF-8 编码最多 72 字节");
        }
        return encoder.encode(password);
    }

    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void update(@PathVariable long id, @Valid @RequestBody AccountInput input, Principal principal) {
        if (principal.getName().equals(Long.toString(id)) && input.role() != Role.SUPER_ADMIN)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "不能撤销自己的超级管理员权限");
        var account = new Administrator();
        account.adminId = id;
        account.adminName = input.name();
        account.adminPhone = input.phone();
        account.adminEmail = input.email();
        account.roleId = accounts.roleId(input.role().name());
        if (input.password() != null) account.adminPassword = encode(input.password());
        if (accounts.update(account) == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id, Principal principal) {
        if (principal.getName().equals(Long.toString(id))) throw new ResponseStatusException(HttpStatus.CONFLICT, "不能删除当前账号");
        if (accounts.deleteById(id) == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
