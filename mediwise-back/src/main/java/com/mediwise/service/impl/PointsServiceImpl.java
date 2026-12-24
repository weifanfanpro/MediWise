package com.mediwise.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.common.exception.BizException;
import com.mediwise.entity.UserPointsLog;
import com.mediwise.entity.UserPointsWallet;
import com.mediwise.mapper.UserPointsLogMapper;
import com.mediwise.mapper.UserPointsWalletMapper;
import com.mediwise.service.PointsService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static com.mediwise.common.constant.AppConstants.REDIS_POINTS_BALANCE;
import static com.mediwise.common.exception.ExceptionMessageConstants.*;

/**
 * {@inheritDoc}
 * <p>实现：钱包余额变更与流水记录在事务内完成，并同步 Redis 缓存。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Service
@RequiredArgsConstructor
public class PointsServiceImpl implements PointsService {

    private final UserPointsWalletMapper walletMapper;
    private final UserPointsLogMapper logMapper;
    private final com.mediwise.common.util.RedisUtil redisUtil;

    @Override
    public UserPointsWallet getWallet(String userId) {
        UserPointsWallet wallet = walletMapper.selectById(userId);
        if (wallet == null) {
            wallet = new UserPointsWallet();
            wallet.setUserId(userId);
            wallet.setPointsBalance(1000);
            wallet.setCreatedAt(LocalDateTime.now());
            wallet.setUpdatedAt(LocalDateTime.now());
            walletMapper.insert(wallet);
        }
        return wallet;
    }

    @Override
    public List<UserPointsLog> getLogs(String userId) {
        return logMapper.selectList(
                new LambdaQueryWrapper<UserPointsLog>()
                        .eq(UserPointsLog::getUserId, userId)
                        .orderByDesc(UserPointsLog::getCreatedAt));
    }

    @Override
    @Transactional
    public void addPoints(String userId, int points, String source, String refId) {
        UserPointsWallet wallet = getWallet(userId);
        wallet.setPointsBalance(wallet.getPointsBalance() + points);
        wallet.setUpdatedAt(LocalDateTime.now());
        walletMapper.updateById(wallet);

        UserPointsLog log = new UserPointsLog();
        log.setUserId(userId);
        log.setType("earn");
        log.setDelta(points);
        log.setSource(source);
        log.setRefId(refId);
        log.setCreatedAt(LocalDateTime.now());
        logMapper.insert(log);

        redisUtil.delete(REDIS_POINTS_BALANCE + userId);
    }

    @Override
    @Transactional
    public void deductPoints(String userId, int points, String source, String refId) {
        UserPointsWallet wallet = getWallet(userId);
        if (wallet.getPointsBalance() < points) {
            throw new BizException(POINTS_INSUFFICIENT);
        }
        wallet.setPointsBalance(wallet.getPointsBalance() - points);
        wallet.setUpdatedAt(LocalDateTime.now());
        walletMapper.updateById(wallet);

        UserPointsLog log = new UserPointsLog();
        log.setUserId(userId);
        log.setType("spend");
        log.setDelta(-points);
        log.setSource(source);
        log.setRefId(refId);
        log.setCreatedAt(LocalDateTime.now());
        logMapper.insert(log);

        redisUtil.delete(REDIS_POINTS_BALANCE + userId);
    }
}
