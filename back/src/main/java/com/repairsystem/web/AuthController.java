package com.repairsystem.web;

import com.repairsystem.security.TokenService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final TokenService tokens;

    AuthController(TokenService tokens) { this.tokens = tokens; }

    public record Login(@NotBlank @Size(max=11) String phone, @NotBlank @Size(max=72) String password) {}

    @PostMapping("/login")
    public TokenService.LoginResult login(@Valid @RequestBody Login request) {
        return tokens.login(request.phone(), request.password());
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @SecurityRequirement(name="bearer")
    public void logout(@RequestHeader("Authorization") String authorization) {
        tokens.logout(authorization);
    }
}
