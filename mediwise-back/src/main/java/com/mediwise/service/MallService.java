package com.mediwise.service;

import com.mediwise.dto.request.CreateOrderRequest;
import com.mediwise.entity.MallOrder;
import com.mediwise.entity.MallProduct;

import java.util.List;

/**
 * App 积分商城服务：商品浏览、积分兑换下单、订单查询与履约状态推进。
 * <p>商品业务标识为 {@code productId}（状态 {@code on} 上架 / {@code off} 下架）；订单对外标识为业务订单号 {@code orderId}（MO 前缀）。
 * 订单状态机为 {@code created}（已创建）→ {@code paid}（已支付）→ {@code packing}（打包中）→ {@code shipping}（配送中）→ {@code delivered}（已送达，终态）。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface MallService {

    /**
     * 查询全部上架中（{@code status=on}）的商品列表，按自增主键 {@code id} 升序排列；下架商品不对 App 展示。
     *
     * @return 上架商品实体列表，无上架商品时返回空列表
     */
    List<MallProduct> getProducts();

    /**
     * 按业务商品编号查询商品详情，不限制上下架状态（下架商品仍可查到，由下单流程拦截购买）。
     *
     * @param productId 对外业务商品编号（{@code product_id}），非自增主键 id
     * @return 商品实体（非 null）
     * @throws com.mediwise.common.exception.BizException 指定业务编号商品不存在（{@code PRODUCT_NOT_FOUND}）时抛出
     */
    MallProduct getProductById(String productId);

    /**
     * 创建积分兑换订单：校验收货地址与商品，扣减积分、写入订单与明细并扣减库存，全部在同一事务内完成。
     * <p>处理顺序：校验收货地址归属当前用户 → 逐项校验商品为上架且库存 ≥ 购买数量并汇总总积分 → 调用 {@link PointsService#deductPoints} 扣减积分
     * （写积分流水，source={@code mallOrder}）→ 生成 {@code status=created} 订单（业务订单号 MO+毫秒时间戳+4位随机数，冗余收货地址 JSON 快照、扣减后积分余额与初始时间线 JSON）→
     * 写入订单明细并按读-改-写逐条扣减商品库存。任一步失败事务整体回滚（积分流水与扣减随之回滚）。</p>
     *
     * @param userId  当前下单用户主键
     * @param request 下单参数：{@code addressId}（本人地址业务 ID）、{@code items}（非空商品明细列表，每项含 productId 与 quantity）
     * @return 创建成功的订单实体（含业务订单号、总积分消耗 {@code pointsCost}、扣减后余额快照等；不含明细列表字段回填）
     * @throws com.mediwise.common.exception.BizException 收货地址不存在或不属于本人（{@code RECEIVE_ADDRESS_NOT_FOUND}）、商品不存在或已下架（{@code REDEEM_PRODUCT_UNAVAILABLE}）、库存不足、积分余额不足（{@code POINTS_INSUFFICIENT}）时抛出并回滚事务
     */
    MallOrder createOrder(String userId, CreateOrderRequest request);

    /**
     * 查询当前用户本人的全部订单（包含所有状态，不含他人订单），按创建时间 {@code createdAt} 倒序排列。
     *
     * @param userId 当前登录用户主键
     * @return 本人订单实体列表（按 orderId 主表记录返回，不含明细列表字段），无订单时返回空列表
     */
    List<MallOrder> getOrders(String userId);

    /**
     * 查询本人订单详情：按业务订单号与归属用户联合匹配，防止越权查看他人订单。
     *
     * @param userId  当前登录用户主键
     * @param orderId 对外业务订单号（{@code order_id}）
     * @return 本人订单实体（非 null）
     * @throws com.mediwise.common.exception.BizException 订单不存在或不属于当前用户（统一抛 {@code ORDER_NOT_FOUND}）时抛出
     */
    MallOrder getOrderById(String userId, String orderId);

    /**
     * 删除本人订单：物理删除订单主表记录及对应的全部订单明细行。
     * <p>重要业务边界：当前实现仅校验订单归属，<b>未限制订单所处状态</b>（即使已发货/已送达也可调用删除），且<b>不退还已扣积分、不恢复商品库存</b>；
     * 方法未声明事务，主表删除与明细删除分步执行。调用方（前端/控制器）须自行控制可删入口。</p>
     *
     * @param userId  当前登录用户主键
     * @param orderId 对外业务订单号（须属于当前用户）
     * @throws com.mediwise.common.exception.BizException 订单不存在或不属于当前用户（{@code ORDER_NOT_FOUND}）时抛出
     */
    void deleteOrder(String userId, String orderId);

    /**
     * 将本人订单推进到下一履约状态，并在 {@code statusTimeline} JSON 中追加新状态节点与时间。
     * <p>状态流转顺序：{@code created} → {@code paid} → {@code packing} → {@code shipping} → {@code delivered}；
     * 已送达为终态不可再推进。本方法不校验用户角色或当前节点对应的操作职责（例如用户也可推进至 paid），仅校验订单归属。事务内提交。</p>
     *
     * @param userId  当前登录用户主键（订单须归属该用户）
     * @param orderId 对外业务订单号（{@code order_id}）
     * @throws com.mediwise.common.exception.BizException 订单不存在或不属于当前用户（{@code ORDER_NOT_FOUND}），或订单已到终态/状态值未识别（{@code ORDER_ALREADY_FINISHED}）时抛出并回滚事务
     */
    void advanceOrder(String userId, String orderId);
}
