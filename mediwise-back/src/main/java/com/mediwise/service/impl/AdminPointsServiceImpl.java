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

import static com.mediwise.common.exception.ExceptionMessageConstants.*;

/**
 * 管理端积分：用户 × 钱包列表、流水查询、手工调整。
 *
 * @author mediwise
 * @date 2026/12/16
 */
@Service
@RequiredArgsConstructor
public class AdminPointsServiceImpl implements AdminPointsService {

    /** App 用户 Mapper，用于查询全量用户及校验用户存在性。 */
    private final UserMapper userMapper;

    /** 用户积分钱包 Mapper，用于批量查询钱包余额。 */
    private final UserPointsWalletMapper walletMapper;

    /** 积分业务服务，处理流水查询及积分增减与缓存失效。 */
    private final PointsService pointsService;

    /**
     * 列出全部用户的积分钱包信息，无钱包用户余额视为 0。
     *
     * @return 按积分余额降序排列的用户钱包视图列表
     */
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

    /**
     * 查询指定用户的积分流水（按创建时间倒序）。
     *
     * @param userId 用户 ID，不能为空或纯空白
     * @return 该用户的积分流水列表
     * @throws BizException userId 为空或对应用户不存在时抛出
     */
    @Override
    public List<UserPointsLog> listLogs(String userId) {
        if (!StringUtils.hasText(userId)) {
            throw new BizException(USER_ID_REQUIRED);
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(USER_NOT_FOUND);
        }
        return pointsService.getLogs(userId);
    }

    /**
     * 手工调整用户积分：points 为正加分、为负扣减对应绝对值。
     * <p>实现：委托 PointsService 在事务内更新钱包、写入流水（source=admin_adjust，refId=reason）并清除 Redis 余额缓存。</p>
     *
     * @param body 调整参数，包含 userId（用户 ID）、points（非 0 整数变动值，支持字符串或数字）、reason（调整原因）
     * @throws BizException body 为空、userId 缺失或用户不存在、points 缺失/非整数/为 0、reason 为空，或扣减时积分余额不足时抛出
     */
    @Override
    public void adjust(Map<String, Object> body) {
        if (body == null) {
            throw new BizException(PARAM_EMPTY);
        }
        String userId = body.get("userId") == null ? null : String.valueOf(body.get("userId")).trim();
        if (!StringUtils.hasText(userId)) {
            throw new BizException(USER_ID_REQUIRED);
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(USER_NOT_FOUND);
        }
        Object rawPoints = body.get("points");
        if (rawPoints == null) {
            throw new BizException(POINTS_VALUE_REQUIRED);
        }
        int points;
        try {
            points = Integer.parseInt(String.valueOf(rawPoints));
        } catch (NumberFormatException e) {
            throw new BizException(POINTS_VALUE_INVALID);
        }
        if (points == 0) {
            throw new BizException(POINTS_VALUE_ZERO);
        }
        String reason = body.get("reason") == null ? "" : String.valueOf(body.get("reason")).trim();
        if (!StringUtils.hasText(reason)) {
            throw new BizException(ADJUST_REASON_REQUIRED);
        }
        // reason 写入流水 refId（现有 PointsService 约定）；source 标记后台调整
        if (points > 0) {
            pointsService.addPoints(userId, points, "admin_adjust", reason);
        } else {
            pointsService.deductPoints(userId, -points, "admin_adjust", reason);
        }
    }
}
