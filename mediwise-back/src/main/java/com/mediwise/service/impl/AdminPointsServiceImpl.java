package com.mediwise.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.common.exception.BizException;
import com.mediwise.dto.response.AdminPointsWalletVO;
import com.mediwise.entity.User;
import com.mediwise.entity.UserPointsLog;
import com.mediwise.entity.UserPointsWallet;
import com.mediwise.mapper.UserMapper;
import com.mediwise.mapper.UserPointsWalletMapper;
import com.mediwise.service.AdminPointsService;
import com.mediwise.service.PointsService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 管理端积分：用户 × 钱包列表、流水查询、手工调整。
 *
 * @author mediwise
 * @date 2026/12/16
 */
@Service
@RequiredArgsConstructor
public class AdminPointsServiceImpl implements AdminPointsService {

    private final UserMapper userMapper;
    private final UserPointsWalletMapper walletMapper;
    private final PointsService pointsService;

    @Override
    public List<AdminPointsWalletVO> listWallets() {
        List<User> users = userMapper.selectList(
                new LambdaQueryWrapper<User>().orderByDesc(User::getCreatedAt));
        List<UserPointsWallet> wallets = walletMapper.selectList(null);
        Map<String, UserPointsWallet> byUser = new HashMap<>();
        for (UserPointsWallet w : wallets) {
            if (w != null && w.getUserId() != null) {
                byUser.put(w.getUserId(), w);
            }
        }

        List<AdminPointsWalletVO> list = new ArrayList<>(users.size());
        for (User u : users) {
            UserPointsWallet w = byUser.get(u.getId());
            list.add(AdminPointsWalletVO.builder()
                    .userId(u.getId())
                    .account(u.getAccount())
                    .nickName(u.getNickName())
                    .phone(u.getPhone())
                    .status(u.getStatus())
                    .memberLevel(u.getMemberLevel())
                    .pointsBalance(w != null && w.getPointsBalance() != null ? w.getPointsBalance() : 0)
                    .walletExists(w != null)
                    .walletUpdatedAt(w != null ? w.getUpdatedAt() : null)
                    .createdAt(u.getCreatedAt())
                    .build());
        }
        // 余额高的靠前，便于运营扫一眼
        list.sort(Comparator
                .comparing((AdminPointsWalletVO v) -> v.getPointsBalance() == null ? 0 : v.getPointsBalance())
                .reversed());
        return list;
    }

    @Override
    public List<UserPointsLog> listLogs(String userId) {
        if (!StringUtils.hasText(userId)) {
            throw new BizException("用户 ID 不能为空");
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException("用户不存在");
        }
        return pointsService.getLogs(userId);
    }

    @Override
    public void adjust(Map<String, Object> body) {
        if (body == null) {
            throw new BizException("参数不能为空");
        }
        String userId = body.get("userId") == null ? null : String.valueOf(body.get("userId")).trim();
        if (!StringUtils.hasText(userId)) {
            throw new BizException("用户 ID 不能为空");
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException("用户不存在");
        }
        Object rawPoints = body.get("points");
        if (rawPoints == null) {
            throw new BizException("积分值不能为空");
        }
        int points;
        try {
            points = Integer.parseInt(String.valueOf(rawPoints));
        } catch (NumberFormatException e) {
            throw new BizException("积分值无效");
        }
        if (points == 0) {
            throw new BizException("积分值不能为 0");
        }
        String reason = body.get("reason") == null ? "" : String.valueOf(body.get("reason")).trim();
        if (!StringUtils.hasText(reason)) {
            throw new BizException("请填写调整原因");
        }
        // reason 写入流水 refId（现有 PointsService 约定）；source 标记后台调整
        if (points > 0) {
            pointsService.addPoints(userId, points, "admin_adjust", reason);
        } else {
            pointsService.deductPoints(userId, -points, "admin_adjust", reason);
        }
    }
}
