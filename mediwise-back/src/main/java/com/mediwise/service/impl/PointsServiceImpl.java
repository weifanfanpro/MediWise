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
 * 用户积分钱包与积分流水服务实现。
 * <p>实现：钱包余额变更与流水记录在事务内完成，并同步 Redis 缓存；新用户首次访问自动创建初始余额为 1000 的钱包。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Service
@RequiredArgsConstructor
public class PointsServiceImpl implements PointsService {

    /** 用户积分钱包表数据访问器。 */
    private final UserPointsWalletMapper walletMapper;
    /** 用户积分流水表数据访问器。 */
    private final UserPointsLogMapper logMapper;
    /** Redis 工具，积分变动后删除余额缓存。 */
    private final com.mediwise.common.util.RedisUtil redisUtil;

    /**
     * {@inheritDoc}
     * <p>实现：按 userId 查询钱包，不存在时惰性初始化并落库（初始积分 1000），不写流水也不清理缓存。</p>
     */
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

    /**
     * {@inheritDoc}
     * <p>实现：按创建时间倒序查询该用户全部积分流水。</p>
     */
    @Override
    public List<UserPointsLog> getLogs(String userId) {
        return logMapper.selectList(
                new LambdaQueryWrapper<UserPointsLog>()
                        .eq(UserPointsLog::getUserId, userId)
                        .orderByDesc(UserPointsLog::getCreatedAt));
    }

    /**
     * {@inheritDoc}
     * <p>实现：事务内增加钱包余额、写入类型为 {@code earn} 的积分流水，并删除 Redis 余额缓存（{@code points:balance:{userId}}）。
     * 幂等补充：当 {@code source=takeMedicine} 且 {@code refId} 非空时先按 (userId, source, refId) 查流水去重，已发放过直接忽略，
     * 与打卡日志唯一键形成双保险，杜绝改期/重试导致同槽位当日重复发积分。</p>
     */
    @Override
    @Transactional
    public void addPoints(String userId, int points, String source, String refId) {
        if ("takeMedicine".equals(source) && refId != null && !refId.isBlank()) {
            Long already = logMapper.selectCount(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<UserPointsLog>()
                    .eq(UserPointsLog::getUserId, userId)
                    .eq(UserPointsLog::getSource, source)
                    .eq(UserPointsLog::getRefId, refId));
            if (already != null && already > 0) {
                return;
            }
        }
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

    /**
     * {@inheritDoc}
     * <p>实现：事务内先校验余额充足，再扣减余额、写入类型为 {@code spend} 且 delta 为负值的流水，并删除 Redis 余额缓存。
     * 注意：余额校验与更新为非原子读改写。</p>
     * @throws BizException 积分余额不足（{@code POINTS_INSUFFICIENT}）时抛出并回滚事务
     */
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
