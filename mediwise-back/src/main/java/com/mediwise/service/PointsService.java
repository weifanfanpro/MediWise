package com.mediwise.service;

import com.mediwise.entity.UserPointsLog;
import com.mediwise.entity.UserPointsWallet;

import java.util.List;

/**
 * 用户积分钱包与积分流水服务。
 * <p>钱包主键即用户主键（{@code userId}），流水表记录每次变动方向（{@code earn}/{@code spend}）、正负变动值 {@code delta}、业务来源 {@code source} 与关联标识 {@code refId}；
 * 每次积分变动后在事务内删除 Redis 余额缓存（键前缀 {@code points:balance:}）。注意：积分加减采用应用层“读-改-写”更新而非原子 SQL 自增，并发同时扣减同一钱包存在超扣风险。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface PointsService {

    /**
     * 查询用户积分钱包；若钱包尚不存在则惰性创建并落库一个初始余额为 <b>1000</b> 的新钱包。
     * <p>副作用：首次访问会写数据库钱包表（不写初始积分流水，也不清理缓存），因此本方法非纯只读操作。</p>
     *
     * @param userId 用户主键（钱包主键与其相同）
     * @return 已存在的或刚初始化的钱包实体（非 null）
     */
    UserPointsWallet getWallet(String userId);

    /**
     * 查询指定用户的全部积分流水，按创建时间 {@code createdAt} 倒序排列（不分页）。
     *
     * @param userId 用户主键；仅按流水表的 userId 过滤，不校验用户表是否存在该用户
     * @return 积分流水列表，无流水或用户不存在时返回空列表
     */
    List<UserPointsLog> getLogs(String userId);

    /**
     * 给用户增加积分：在事务内更新钱包余额、写入类型为 {@code earn} 的积分流水（{@code delta=+points}），提交前删除 Redis 余额缓存。
     * <p>钱包不存在时会先触发初始余额 1000 的惰性建钱包。调用方须保证 {@code points} 为正整数，本方法本身不做正负值校验。</p>
     *
     * @param userId 目标用户主键
     * @param points 增加的分值（业务约定为正整数；流水 {@code delta} 记为该值）
     * @param source 业务来源标识（如 {@code takeMedicine}、{@code admin_adjust}，写入流水 source 字段）
     * @param refId  关联业务标识或备注（如提醒 id、调整原因，可为 null；写入流水 refId 字段）
     */
    void addPoints(String userId, int points, String source, String refId);

    /**
     * 扣减用户积分：先校验钱包余额 ≥ 待扣分值，在事务内扣减余额、写入类型为 {@code spend} 且 {@code delta=-points} 的流水，并删除 Redis 余额缓存。
     * <p>余额不足时抛出业务异常并回滚事务，不产生扣减与流水；钱包不存在时先按 1000 初始余额创建再判断。采用读-改-写非原子更新，高并发同钱包扣减需谨慎。</p>
     *
     * @param userId 目标用户主键
     * @param points 扣减的分值（正整数；流水中的 {@code delta} 记为负数 {@code -points}）
     * @param source 业务来源标识（如 {@code mallOrder}、{@code admin_adjust}）
     * @param refId  关联业务标识或备注（如订单关联 id、调整原因，可为 null）
     * @throws com.mediwise.common.exception.BizException 钱包当前积分余额小于 {@code points}（积分不足，{@code POINTS_INSUFFICIENT}）时抛出并回滚事务
     */
    void deductPoints(String userId, int points, String source, String refId);
}
