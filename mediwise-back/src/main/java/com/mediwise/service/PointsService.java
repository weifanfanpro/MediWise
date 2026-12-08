package com.mediwise.service;

import com.mediwise.entity.UserPointsLog;
import com.mediwise.entity.UserPointsWallet;

import java.util.List;

public interface PointsService {
    UserPointsWallet getWallet(String userId);
    List<UserPointsLog> getLogs(String userId);
    void addPoints(String userId, int points, String source, String refId);
    void deductPoints(String userId, int points, String source, String refId);
}
