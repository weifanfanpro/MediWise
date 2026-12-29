package com.mediwise.service;

import com.mediwise.entity.MallProduct;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 管理端积分商城商品维护服务。
 * <p>商品业务标识为 {@code productId}（区别于自增主键 id），上下架状态 {@code status} 取值为 {@code on}（上架）/ {@code off}（下架）。</p>
 *
 * @author mediwise
 * @date 2026/12/29
 */
public interface AdminProductService {

    /**
     * 查询全部商城商品（含上架与下架），不做状态筛选与显式排序。
     *
     * @return 商品实体列表，空表时返回空列表
     */
    List<MallProduct> list();

    /**
     * 新增或更新商城商品：仅当传入非空 {@code productId} 且能命中已有商品业务编号时执行更新，否则一律新建商品。
     * <p>新建时业务编号统一重新生成为 {@code "p" + 当前毫秒时间戳}（外部传入但未命中已有商品的新 productId 不会被沿用）；
     * {@code status} 仅接受 {@code on}/{@code off}，新建未传时默认 {@code on}；{@code pointsPrice}、{@code stock} 缺省或非整数时回退为 0。</p>
     *
     * @param body 商品参数：{@code name}（必填非空白）、{@code productId}（可选，命中已有商品则更新）、{@code description}、{@code coverUrl}、{@code pointsPrice}、{@code stock}、{@code status}
     * @throws com.mediwise.common.exception.BizException 商品名称 {@code name} 为 null、空串或纯空白（{@code PRODUCT_NAME_REQUIRED}）时抛出
     */
    void save(Map<String, Object> body);

    /**
     * 按业务商品编号物理删除商城商品；不联动处理引用该商品的历史订单明细。
     *
     * @param productId 业务商品编号（{@code product_id}）；不存在或传 null 时静默忽略，不抛异常
     */
    void delete(String productId);

    /**
     * 上传商品封面图片到 MinIO 并返回可访问 URL。
     * <p>图片写入商城桶下 {@code products/temp} 临时目录（尚未关联具体商品编号）；后续调用 {@link #save} 时把返回的 URL 写入 {@code coverUrl} 才完成商品绑定。</p>
     *
     * @param file 封面图片文件，不能为空且 Content-Type 必须以 {@code image/} 开头
     * @return 上传后的图片可访问 URL
     * @throws com.mediwise.common.exception.BizException 文件为 null 或内容为空（{@code IMAGE_SELECT_REQUIRED}）、MIME 类型非图片（{@code IMAGE_TYPE_ONLY}）或 MinIO 上传失败时抛出
     */
    String uploadCover(MultipartFile file);
}
