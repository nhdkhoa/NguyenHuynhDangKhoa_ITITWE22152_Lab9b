package com.example.customerapi.service;

import com.example.customerapi.dto.*;
import com.example.customerapi.entity.Role;

import java.util.List;
import java.util.Map;

public interface UserService {

    // Auth (9A)
    LoginResponseDTO login(LoginRequestDTO loginRequest);
    UserResponseDTO register(RegisterRequestDTO registerRequest);
    UserResponseDTO getCurrentUser(String username);

    // EX6
    Map<String, String> changePassword(String username, ChangePasswordDTO dto);

    // EX7
    Map<String, Object> forgotPassword(ForgotPasswordDTO dto);
    Map<String, String> resetPassword(ResetPasswordDTO dto);

    // EX8
    UserResponseDTO getProfile(String username);
    UserResponseDTO updateProfile(String username, UpdateProfileDTO dto);
    Map<String, String> deleteAccount(String username, String password);

    // EX9 - Admin
    List<UserResponseDTO> getAllUsers();
    UserResponseDTO updateUserRole(Long userId, Role role);
    UserResponseDTO toggleUserStatus(Long userId);

    // EX9 - Refresh token
    LoginResponseDTO refreshAccessToken(String refreshToken);
    Map<String, String> logout(String refreshToken);
}
