package com.example.customerapi.service;

import com.example.customerapi.entity.RefreshToken;
import com.example.customerapi.entity.User;

public interface RefreshTokenService {

    RefreshToken createRefreshToken(User user);

    RefreshToken verifyExpiration(RefreshToken token);

    void deleteByUser(User user);

    void deleteByToken(String token);
}
