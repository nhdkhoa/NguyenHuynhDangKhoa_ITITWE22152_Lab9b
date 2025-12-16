package com.example.customerapi.service;

import com.example.customerapi.dto.*;
import com.example.customerapi.entity.RefreshToken;
import com.example.customerapi.entity.Role;
import com.example.customerapi.entity.User;
import com.example.customerapi.exception.BadRequestException;
import com.example.customerapi.exception.DuplicateResourceException;
import com.example.customerapi.exception.ResourceNotFoundException;
import com.example.customerapi.repository.RefreshTokenRepository;
import com.example.customerapi.repository.UserRepository;
import com.example.customerapi.security.JwtTokenProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@Transactional
public class UserServiceImpl implements UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtTokenProvider tokenProvider;
    private final RefreshTokenService refreshTokenService;
    private final RefreshTokenRepository refreshTokenRepository;

    @Value("${app.resetTokenExpirationMinutes:60}")
    private int resetTokenExpirationMinutes;

    public UserServiceImpl(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            AuthenticationManager authenticationManager,
            JwtTokenProvider tokenProvider,
            RefreshTokenService refreshTokenService,
            RefreshTokenRepository refreshTokenRepository
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.tokenProvider = tokenProvider;
        this.refreshTokenService = refreshTokenService;
        this.refreshTokenRepository = refreshTokenRepository;
    }

    // ===================== 9A =====================
    @Override
    public LoginResponseDTO login(LoginRequestDTO loginRequest) {

        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(
                        loginRequest.getUsername(),
                        loginRequest.getPassword()
                )
        );
        SecurityContextHolder.getContext().setAuthentication(authentication);

        String accessToken = tokenProvider.generateToken(authentication);

        User user = userRepository.findByUsername(loginRequest.getUsername())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        RefreshToken refreshToken = refreshTokenService.createRefreshToken(user);

        return new LoginResponseDTO(
                accessToken,
                refreshToken.getToken(),
                user.getUsername(),
                user.getEmail(),
                user.getRole().name()
        );
    }

    @Override
    public UserResponseDTO register(RegisterRequestDTO registerRequest) {

        if (Boolean.TRUE.equals(userRepository.existsByUsername(registerRequest.getUsername()))) {
            throw new DuplicateResourceException("Username already exists");
        }
        if (Boolean.TRUE.equals(userRepository.existsByEmail(registerRequest.getEmail()))) {
            throw new DuplicateResourceException("Email already exists");
        }

        User user = new User();
        user.setUsername(registerRequest.getUsername());
        user.setEmail(registerRequest.getEmail());
        user.setPassword(passwordEncoder.encode(registerRequest.getPassword()));
        user.setFullName(registerRequest.getFullName());
        user.setRole(Role.USER);
        user.setIsActive(true);

        User saved = userRepository.save(user);
        return convertToDTO(saved);
    }

    @Override
    public UserResponseDTO getCurrentUser(String username) {
        return getProfile(username);
    }

    // ===================== EX6: Change Password =====================
    @Override
    public Map<String, String> changePassword(String username, ChangePasswordDTO dto) {

        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        if (!passwordEncoder.matches(dto.getCurrentPassword(), user.getPassword())) {
            throw new BadRequestException("Current password is incorrect");
        }
        if (!dto.getNewPassword().equals(dto.getConfirmPassword())) {
            throw new BadRequestException("New password and confirm password do not match");
        }

        user.setPassword(passwordEncoder.encode(dto.getNewPassword()));
        userRepository.save(user);

        // security: revoke refresh tokens => force re-login on other devices
        refreshTokenService.deleteByUser(user);

        Map<String, String> res = new HashMap<>();
        res.put("message", "Password changed successfully");
        return res;
    }

    // ===================== EX7: Forgot / Reset Password =====================
    @Override
    public Map<String, Object> forgotPassword(ForgotPasswordDTO dto) {

        User user = userRepository.findByEmail(dto.getEmail())
                .orElseThrow(() -> new ResourceNotFoundException("User not found with email: " + dto.getEmail()));

        String token = java.util.UUID.randomUUID().toString();
        LocalDateTime expiry = LocalDateTime.now().plusMinutes(resetTokenExpirationMinutes);

        user.setResetToken(token);
        user.setResetTokenExpiry(expiry);
        userRepository.save(user);

        Map<String, Object> res = new HashMap<>();
        res.put("message", "Reset token generated successfully");
        res.put("resetToken", token);
        res.put("expiresAt", expiry.toString());
        return res;
    }

    @Override
    public Map<String, String> resetPassword(ResetPasswordDTO dto) {

        if (!dto.getNewPassword().equals(dto.getConfirmPassword())) {
            throw new BadRequestException("New password and confirm password do not match");
        }

        User user = userRepository.findByResetToken(dto.getResetToken())
                .orElseThrow(() -> new BadRequestException("Invalid reset token"));

        if (user.getResetTokenExpiry() == null || user.getResetTokenExpiry().isBefore(LocalDateTime.now())) {
            throw new BadRequestException("Reset token expired");
        }

        user.setPassword(passwordEncoder.encode(dto.getNewPassword()));
        user.setResetToken(null);
        user.setResetTokenExpiry(null);
        userRepository.save(user);

        // revoke refresh token
        refreshTokenService.deleteByUser(user);

        Map<String, String> res = new HashMap<>();
        res.put("message", "Password reset successfully");
        return res;
    }

    // ===================== EX8: User Profile + Delete Account =====================
    @Override
    public UserResponseDTO getProfile(String username) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        return convertToDTO(user);
    }

    @Override
    public UserResponseDTO updateProfile(String username, UpdateProfileDTO dto) {

        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        userRepository.findByEmail(dto.getEmail()).ifPresent(existing -> {
            if (!existing.getId().equals(user.getId())) {
                throw new DuplicateResourceException("Email already exists");
            }
        });

        user.setFullName(dto.getFullName());
        user.setEmail(dto.getEmail());

        User saved = userRepository.save(user);
        return convertToDTO(saved);
    }

    @Override
    public Map<String, String> deleteAccount(String username, String password) {

        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        if (!passwordEncoder.matches(password, user.getPassword())) {
            throw new BadRequestException("Password is incorrect");
        }

        // soft delete (deactivate)
        user.setIsActive(false);
        userRepository.save(user);

        refreshTokenService.deleteByUser(user);

        Map<String, String> res = new HashMap<>();
        res.put("message", "Account deleted successfully");
        return res;
    }

    // ===================== EX9: Admin (List users, update role, toggle status) =====================
    @Override
    public List<UserResponseDTO> getAllUsers() {
        return userRepository.findAll().stream().map(this::convertToDTO).toList();
    }

    @Override
    public UserResponseDTO updateUserRole(Long userId, Role role) {

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        user.setRole(role);
        User saved = userRepository.save(user);
        return convertToDTO(saved);
    }

    @Override
    public UserResponseDTO toggleUserStatus(Long userId) {

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        boolean newStatus = !Boolean.TRUE.equals(user.getIsActive());
        user.setIsActive(newStatus);

        User saved = userRepository.save(user);

        if (!newStatus) {
            // deactivated => revoke refresh tokens
            refreshTokenService.deleteByUser(saved);
        }

        return convertToDTO(saved);
    }

    // ===================== EX9: Refresh Token =====================
    @Override
    public LoginResponseDTO refreshAccessToken(String refreshToken) {

        RefreshToken token = refreshTokenRepository.findByToken(refreshToken)
                .orElseThrow(() -> new BadRequestException("Invalid refresh token"));

        refreshTokenService.verifyExpiration(token);

        User user = token.getUser();
        if (!Boolean.TRUE.equals(user.getIsActive())) {
            throw new BadRequestException("User is deactivated");
        }

        String newAccessToken = tokenProvider.generateTokenFromUsername(user.getUsername());

        return new LoginResponseDTO(
                newAccessToken,
                token.getToken(),
                user.getUsername(),
                user.getEmail(),
                user.getRole().name()
        );
    }

    @Override
    public Map<String, String> logout(String refreshToken) {
        if (refreshToken != null && !refreshToken.isBlank()) {
            refreshTokenService.deleteByToken(refreshToken);
        }
        Map<String, String> res = new HashMap<>();
        res.put("message", "Logged out successfully");
        return res;
    }

    // ===================== helper =====================
    private UserResponseDTO convertToDTO(User user) {
        return new UserResponseDTO(
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                user.getFullName(),
                user.getRole().name(),
                user.getIsActive(),
                user.getCreatedAt()
        );
    }
}
