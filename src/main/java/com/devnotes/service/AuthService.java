package com.devnotes.service;

import com.devnotes.api.dto.LoginRequest;
import com.devnotes.api.dto.LoginResponse;
import com.devnotes.api.dto.UserProfileResponse;
import com.devnotes.domain.User;
import com.devnotes.exception.InvalidCredentialsException;
import com.devnotes.repository.UserRepository;
import com.devnotes.security.JwtTokenService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final String TOKEN_TYPE = "Bearer";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtTokenService jwtTokenService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
    }

    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest request) {
        User user = userRepository.findByUsername(request.username().trim())
                .orElseThrow(() -> new InvalidCredentialsException("Invalid username or password"));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new InvalidCredentialsException("Invalid username or password");
        }

        String token = jwtTokenService.issueToken(user);
        UserProfileResponse profile = new UserProfileResponse(
                user.getId(),
                user.getUsername(),
                user.getDisplayName(),
                user.getTeam().getId(),
                user.getTeam().getName());

        return new LoginResponse(token, TOKEN_TYPE, jwtTokenService.getExpirationSeconds(), profile);
    }
}
