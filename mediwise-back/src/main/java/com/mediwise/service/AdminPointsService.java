package com.mediwise.service;

import com.mediwise.dto.response.AdminPointsWalletVO;
import com.mediwise.entity.UserPointsLog;

import java.util.List;
import java.util.Map;

/**
 * 管理端积分钱包与流水。
 *
 * @author mediwise
 * @date 2026/12/16
 */
public interface AdminPointsService {

    /**
     * 列出全部用户及其积分余额（无钱包视为 0）。
     */
    List<AdminPointsWalletVO> listWallets();

    /**
     * 某用户积分流水（倒序）。
     */
    List<UserPointsLog> listLogs(String userId);

    /**
     * 手工调整积分：body 含 userId、points、reason。
     */
    void adjust(Map<String, Object> body);
}
